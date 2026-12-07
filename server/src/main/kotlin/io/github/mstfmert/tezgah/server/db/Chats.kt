package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.crypto.MessageCrypto
import io.github.mstfmert.tezgah.server.media.MediaStorage
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.MessageKind
import io.github.mstfmert.tezgah.shared.SafetyFlag
import io.github.mstfmert.tezgah.shared.SystemMessageCode
import java.sql.ResultSet
import java.time.Instant
import java.util.UUID

class ConversationRow(
    val id: UUID,
    val listingId: UUID,
    val buyerId: UUID,
    val sellerId: UUID,
    val key: MessageCrypto.WrappedKey,
) {
    val participants get() = listOf(buyerId, sellerId)
    fun other(userId: UUID) = if (userId == buyerId) sellerId else buyerId
}

/**
 * Conversations and messages. Message text is encrypted before it reaches the database; every
 * message gets the next sequence number of its conversation, so clients can sync with "after N"
 * and never miss or duplicate a message.
 */
class Chats(private val crypto: MessageCrypto, private val media: MediaStorage) {

    fun find(tx: Tx, id: UUID, forUpdate: Boolean = false): ConversationRow? = tx.queryOne(
        "SELECT id, listing_id, buyer_id, seller_id, wrapped_key, key_id FROM conversations WHERE id = ?${if (forUpdate) " FOR UPDATE" else ""}",
        id,
    ) { it.toRow() }

    fun findByListingAndBuyer(tx: Tx, listingId: UUID, buyerId: UUID): ConversationRow? = tx.queryOne(
        "SELECT id, listing_id, buyer_id, seller_id, wrapped_key, key_id FROM conversations WHERE listing_id = ? AND buyer_id = ?",
        listingId,
        buyerId,
    ) { it.toRow() }

    fun idsForListing(tx: Tx, listingId: UUID): List<UUID> =
        tx.query("SELECT id FROM conversations WHERE listing_id = ?", listingId) { it.uuid("id") }

    /** Creates the conversation with a safety-tips system message as its first entry. */
    fun create(tx: Tx, listingId: UUID, buyerId: UUID, sellerId: UUID, now: Long): Pair<ConversationRow, MessageDto> {
        val id = Ids.new(now)
        val key = crypto.newConversationKey(id)
        val inserted = tx.update(
            """
            INSERT INTO conversations (id, listing_id, buyer_id, seller_id, wrapped_key, key_id, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (listing_id, buyer_id) DO NOTHING
            """.trimIndent(),
            id,
            listingId,
            buyerId,
            sellerId,
            key.bytes,
            key.keyId,
            Instant.ofEpochMilli(now),
        )
        check(inserted == 1) { "Conversation already exists" }
        val row = ConversationRow(id, listingId, buyerId, sellerId, key)
        return row to appendSystem(tx, id, SystemMessageCode.SAFETY_TIPS, now)
    }

    /** The message this sender already sent with this client id, if any (a retried send). */
    fun findByClientId(tx: Tx, conversation: ConversationRow, senderId: UUID, clientMessageId: String): MessageDto? = tx.queryOne(
        "$MESSAGE_SELECT WHERE conversation_id = ? AND sender_id = ? AND client_message_id = ?",
        conversation.id,
        senderId,
        clientMessageId,
    ) { it.toMessage(conversation) }

    /** Call with the conversation row locked (find(forUpdate = true)) so sequence numbers never collide. */
    fun appendText(tx: Tx, conversation: ConversationRow, senderId: UUID, text: String, safety: Set<SafetyFlag>, clientMessageId: String, now: Long): MessageDto {
        val seq = nextSeq(tx, conversation.id, now)
        val id = Ids.new(now)
        val sealed = crypto.encrypt(conversation.id, conversation.key, seq, senderId, text)
        val flags = safety.map { it.name }.sorted()
        tx.update(
            """
            INSERT INTO messages (id, conversation_id, seq, sender_id, kind, ciphertext, nonce, safety, client_message_id, created_at)
            VALUES (?, ?, ?, ?, 'TEXT', ?, ?, ?, ?, ?)
            """.trimIndent(),
            id, conversation.id, seq, senderId, sealed.ciphertext, sealed.nonce, SqlArray("text", flags), clientMessageId, Instant.ofEpochMilli(now),
        )
        // The sender has obviously read everything up to their own message.
        markRead(tx, conversation, senderId, seq)
        return MessageDto(
            id.toString(), conversation.id.toString(), seq, senderId.toString(), MessageKind.TEXT, text, null, now,
            safety.sortedBy { it.name }, clientMessageId,
        )
    }

    /** An offer carries only an amount, no text. Call with the conversation row locked. */
    fun appendOffer(tx: Tx, conversation: ConversationRow, senderId: UUID, amountKurus: Long, clientMessageId: String, now: Long): MessageDto {
        val seq = nextSeq(tx, conversation.id, now)
        val id = Ids.new(now)
        tx.update(
            """
            INSERT INTO messages (id, conversation_id, seq, sender_id, kind, amount_kurus, client_message_id, created_at)
            VALUES (?, ?, ?, ?, 'OFFER', ?, ?, ?)
            """.trimIndent(),
            id,
            conversation.id,
            seq,
            senderId,
            amountKurus,
            clientMessageId,
            Instant.ofEpochMilli(now),
        )
        markRead(tx, conversation, senderId, seq)
        return MessageDto(
            id.toString(), conversation.id.toString(), seq, senderId.toString(), MessageKind.OFFER, "", null, now,
            clientMessageId = clientMessageId, amountKurus = amountKurus,
        )
    }

    /** The offers in a conversation, oldest first, with whatever answered them. */
    fun offerHistory(tx: Tx, conversation: ConversationRow): List<MessageDto> = tx.query(
        "$MESSAGE_SELECT WHERE conversation_id = ? AND (kind = 'OFFER' OR reply_to IS NOT NULL) ORDER BY seq",
        conversation.id,
    ) { it.toMessage(conversation) }

    /** The seller's answer to an offer: a system message pointing back at it. */
    fun appendOfferAnswer(tx: Tx, conversation: ConversationRow, offer: MessageDto, accepted: Boolean, now: Long): MessageDto {
        val seq = nextSeq(tx, conversation.id, now)
        val id = Ids.new(now)
        val code = if (accepted) SystemMessageCode.OFFER_ACCEPTED else SystemMessageCode.OFFER_DECLINED
        tx.update(
            "INSERT INTO messages (id, conversation_id, seq, kind, system_code, amount_kurus, reply_to, created_at) VALUES (?, ?, ?, 'SYSTEM', ?, ?, ?, ?)",
            id,
            conversation.id,
            seq,
            code,
            offer.amountKurus,
            UUID.fromString(offer.id),
            Instant.ofEpochMilli(now),
        )
        return MessageDto(
            id.toString(), conversation.id.toString(), seq, null, MessageKind.SYSTEM, "", code, now,
            amountKurus = offer.amountKurus, replyTo = offer.id,
        )
    }

    /** System messages are written only by the server and carry a code, never user text. */
    fun appendSystem(tx: Tx, conversationId: UUID, code: SystemMessageCode, now: Long): MessageDto {
        val seq = nextSeq(tx, conversationId, now)
        val id = Ids.new(now)
        tx.update(
            "INSERT INTO messages (id, conversation_id, seq, kind, system_code, created_at) VALUES (?, ?, ?, 'SYSTEM', ?, ?)",
            id,
            conversationId,
            seq,
            code,
            Instant.ofEpochMilli(now),
        )
        return MessageDto(id.toString(), conversationId.toString(), seq, null, MessageKind.SYSTEM, "", code, now)
    }

    private fun nextSeq(tx: Tx, conversationId: UUID, now: Long): Long =
        tx.queryOne(
            "UPDATE conversations SET last_seq = last_seq + 1, last_message_at = ? WHERE id = ? RETURNING last_seq",
            Instant.ofEpochMilli(now),
            conversationId,
        ) { it.getLong(1) }!!

    /** Messages after [afterSeq] (sync), or before [beforeSeq] (scrolling back); newest last. */
    fun messages(tx: Tx, conversation: ConversationRow, afterSeq: Long?, beforeSeq: Long?, limit: Int): List<MessageDto> {
        val rows = when {
            afterSeq != null -> tx.query("$MESSAGE_SELECT WHERE conversation_id = ? AND seq > ? ORDER BY seq ASC LIMIT ?", conversation.id, afterSeq, limit) { it.toMessage(conversation) }
            beforeSeq != null -> tx.query("$MESSAGE_SELECT WHERE conversation_id = ? AND seq < ? ORDER BY seq DESC LIMIT ?", conversation.id, beforeSeq, limit) { it.toMessage(conversation) }.reversed()
            else -> tx.query("$MESSAGE_SELECT WHERE conversation_id = ? ORDER BY seq DESC LIMIT ?", conversation.id, limit) { it.toMessage(conversation) }.reversed()
        }
        return rows
    }

    /**
     * One reported message and its conversation, for a moderator. Only the reported message is
     * decrypted: the rest of the conversation stays private.
     */
    fun reportedMessage(tx: Tx, messageId: UUID): Pair<ConversationRow, MessageDto>? {
        val conversationId = tx.queryOne("SELECT conversation_id FROM messages WHERE id = ?", messageId) { it.uuid("conversation_id") } ?: return null
        val conversation = find(tx, conversationId) ?: return null
        val message = tx.queryOne("$MESSAGE_SELECT WHERE id = ?", messageId) { it.toMessage(conversation) } ?: return null
        return conversation to message
    }

    /** Moves the user's read marker forward (never back). Returns true if it moved. */
    fun markRead(tx: Tx, conversation: ConversationRow, userId: UUID, upToSeq: Long): Boolean {
        val column = if (userId == conversation.buyerId) "buyer_read_seq" else "seller_read_seq"
        return tx.update(
            "UPDATE conversations SET $column = LEAST(?, last_seq) WHERE id = ? AND $column < LEAST(?, last_seq)",
            upToSeq,
            conversation.id,
            upToSeq,
        ) > 0
    }

    fun list(tx: Tx, userId: UUID): List<ConversationDto> = query(tx, "(c.buyer_id = ? OR c.seller_id = ?)", listOf(userId, userId), userId)

    fun dto(tx: Tx, id: UUID, userId: UUID): ConversationDto? = query(tx, "c.id = ?", listOf(id), userId).firstOrNull()

    private fun query(tx: Tx, where: String, params: List<Any?>, userId: UUID): List<ConversationDto> = tx.query(
        """
        SELECT c.id, c.listing_id, c.buyer_id, c.seller_id, c.wrapped_key, c.key_id, c.last_seq, c.last_message_at,
               CASE WHEN c.buyer_id = ? THEN c.buyer_read_seq ELSE c.seller_read_seq END AS my_read_seq,
               l.title, l.price_kurus, l.negotiable, l.status, l.deleted_at IS NOT NULL AS listing_deleted,
               (SELECT p.thumb_key FROM photos p WHERE p.listing_id = l.id ORDER BY p.position LIMIT 1) AS thumb_key,
               o.id AS o_id, o.display_name AS o_display_name, o.created_at AS o_created_at, o.phone_verified_at IS NOT NULL AS o_phone_verified,
               EXISTS (SELECT 1 FROM blocks b WHERE b.blocker_id = ? AND b.blocked_id = o.id) AS blocked_by_me,
               EXISTS (SELECT 1 FROM blocks b WHERE b.blocker_id = o.id AND b.blocked_id = ?) AS blocked_me,
               m.seq AS m_seq, m.sender_id AS m_sender, m.kind AS m_kind, m.system_code AS m_code, m.ciphertext AS m_ct, m.nonce AS m_nonce, m.amount_kurus AS m_amount,
               (SELECT count(*) FROM messages um WHERE um.conversation_id = c.id
                    AND um.seq > CASE WHEN c.buyer_id = ? THEN c.buyer_read_seq ELSE c.seller_read_seq END
                    AND (um.sender_id IS NULL OR um.sender_id <> ?)) AS unread
        FROM conversations c
        JOIN listings l ON l.id = c.listing_id
        JOIN users o ON o.id = CASE WHEN c.buyer_id = ? THEN c.seller_id ELSE c.buyer_id END
        LEFT JOIN messages m ON m.conversation_id = c.id AND m.seq = c.last_seq
        WHERE $where
        ORDER BY c.last_message_at DESC NULLS LAST, c.id DESC
        LIMIT 200
        """.trimIndent(),
        userId,
        userId,
        userId,
        userId,
        userId,
        userId,
        *params.toTypedArray(),
    ) { rs ->
        val row = rs.toRow()
        val lastKind = rs.getString("m_kind")?.let { MessageKind.valueOf(it) }
        val preview = if (lastKind == MessageKind.TEXT) {
            decryptOrEmpty(row, rs.getLong("m_seq"), rs.uuidOrNull("m_sender"), rs.getBytes("m_nonce"), rs.getBytes("m_ct"))
        } else {
            null
        }
        val lastAmount = rs.getLong("m_amount").takeUnless { rs.wasNull() }
        val listingStatus = if (rs.getBoolean("listing_deleted")) ListingStatus.REMOVED else ListingStatus.valueOf(rs.getString("status"))
        ConversationDto(
            id = row.id.toString(),
            listingId = row.listingId.toString(),
            listingTitle = rs.getString("title"),
            listingPhotoUrl = rs.getString("thumb_key")?.let { media.url(it) },
            listingPriceKurus = rs.getLong("price_kurus"),
            listingStatus = listingStatus,
            listingNegotiable = rs.getBoolean("negotiable"),
            otherUser = rs.toUserDto("o_"),
            isSeller = row.sellerId == userId,
            lastMessage = preview,
            lastMessageAt = rs.millisOrNull("last_message_at"),
            lastSeq = rs.getLong("last_seq"),
            unreadCount = rs.getInt("unread"),
            blockedByMe = rs.getBoolean("blocked_by_me"),
            blockedMe = rs.getBoolean("blocked_me"),
            lastMessageKind = lastKind?.takeIf { lastAmount != null },
            lastSystemCode = rs.getString("m_code")?.takeIf { lastAmount != null }?.let { SystemMessageCode.valueOf(it) },
            lastAmountKurus = lastAmount,
        )
    }

    /** All messages a user took part in, decrypted, for their personal data export. */
    fun exportFor(tx: Tx, userId: UUID): List<Pair<ConversationRow, List<MessageDto>>> {
        val conversations = tx.query(
            "SELECT id, listing_id, buyer_id, seller_id, wrapped_key, key_id FROM conversations WHERE buyer_id = ? OR seller_id = ? ORDER BY created_at",
            userId,
            userId,
        ) { it.toRow() }
        return conversations.map { c -> c to tx.query("$MESSAGE_SELECT WHERE conversation_id = ? ORDER BY seq", c.id) { it.toMessage(c) } }
    }

    /** Erases the text of everything a deleted account wrote (run some time after deletion). */
    fun purgeMessagesFrom(tx: Tx, userId: UUID): Int =
        tx.update("UPDATE messages SET ciphertext = NULL, nonce = NULL, safety = '{}' WHERE sender_id = ? AND ciphertext IS NOT NULL", userId)

    private fun ResultSet.toRow() = ConversationRow(
        id = uuid("id"),
        listingId = uuid("listing_id"),
        buyerId = uuid("buyer_id"),
        sellerId = uuid("seller_id"),
        key = MessageCrypto.WrappedKey(getBytes("wrapped_key"), getString("key_id")),
    )

    private fun ResultSet.toMessage(conversation: ConversationRow): MessageDto {
        val kind = MessageKind.valueOf(getString("kind"))
        val seq = getLong("seq")
        val sender = uuidOrNull("sender_id")
        return MessageDto(
            id = uuid("id").toString(),
            conversationId = conversation.id.toString(),
            seq = seq,
            senderId = sender?.toString(),
            kind = kind,
            text = if (kind == MessageKind.TEXT) decryptOrEmpty(conversation, seq, sender, getBytes("nonce"), getBytes("ciphertext")) else "",
            systemCode = getString("system_code")?.let { SystemMessageCode.valueOf(it) },
            sentAt = millis("created_at"),
            safety = stringArray("safety").mapNotNull { name -> SafetyFlag.entries.firstOrNull { it.name == name } },
            clientMessageId = getString("client_message_id"),
            amountKurus = getLong("amount_kurus").takeUnless { wasNull() },
            replyTo = uuidOrNull("reply_to")?.toString(),
        )
    }

    /** Text of a purged message is gone for good; clients show "message deleted" for empty text. */
    private fun decryptOrEmpty(conversation: ConversationRow, seq: Long, sender: UUID?, nonce: ByteArray?, ciphertext: ByteArray?): String {
        if (sender == null || nonce == null || ciphertext == null) return ""
        return crypto.decrypt(conversation.id, conversation.key, seq, sender, nonce, ciphertext)
    }

    companion object {
        private const val MESSAGE_SELECT =
            "SELECT id, seq, sender_id, kind, system_code, ciphertext, nonce, safety, client_message_id, amount_kurus, reply_to, created_at FROM messages"
    }
}
