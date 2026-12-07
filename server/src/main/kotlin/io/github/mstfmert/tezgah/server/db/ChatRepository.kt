package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.MessageDto
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.insertAndGetId
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.update

class ChatRepository(private val db: Db) {

    data class Participants(val buyerId: Long, val sellerId: Long) {
        fun contains(userId: Long) = userId == buyerId || userId == sellerId
        val both get() = listOf(buyerId, sellerId)
    }

    /** Opens (or reuses) the buyer's conversation about a listing. */
    suspend fun start(listingId: Long, buyerId: Long, now: Long = System.currentTimeMillis()): ConversationDto = db.query {
        val listingRow = Listings.selectAll().where { Listings.id eq listingId }.singleOrNull()
            ?: throw ApiException.notFound("Listing")
        val sellerId = listingRow[Listings.seller].value
        if (sellerId == buyerId) throw ApiException.badRequest("You can't message yourself about your own listing")
        val existing = Conversations.selectAll()
            .where { (Conversations.listing eq listingId) and (Conversations.buyer eq buyerId) }
            .singleOrNull()?.get(Conversations.id)?.value
        val id = existing ?: Conversations.insertAndGetId {
            it[Conversations.listing] = listingId
            it[buyer] = buyerId
            it[seller] = sellerId
            it[createdAt] = now
        }.value
        conversationsFor(buyerId, onlyId = id).single()
    }

    suspend fun participants(conversationId: Long): Participants = db.query {
        Conversations.selectAll().where { Conversations.id eq conversationId }.singleOrNull()
            ?.let { Participants(it[Conversations.buyer].value, it[Conversations.seller].value) }
    } ?: throw ApiException.notFound("Conversation")

    suspend fun list(userId: Long): List<ConversationDto> = db.query { conversationsFor(userId) }

    /** Messages oldest-first. [beforeId] pages backwards through history. Marks them read for [userId]. */
    suspend fun messages(conversationId: Long, userId: Long, beforeId: Long?, limit: Int): List<MessageDto> = db.query {
        var condition = Messages.conversation eq conversationId
        if (beforeId != null) condition = condition and (Messages.id less beforeId)
        val page = Messages.selectAll().where { condition }
            .orderBy(Messages.id to SortOrder.DESC)
            .limit(limit)
            .map { it.toMessage() }
            .reversed()
        if (beforeId == null) markRead(conversationId, userId, page.lastOrNull()?.id)
        page
    }

    suspend fun send(conversationId: Long, senderId: Long, text: String, now: Long = System.currentTimeMillis()): MessageDto =
        db.query {
            val id = Messages.insertAndGetId {
                it[conversation] = conversationId
                it[sender] = senderId
                it[Messages.text] = text.trim()
                it[sentAt] = now
            }.value
            Conversations.update({ Conversations.id eq conversationId }) { it[lastMessageAt] = now }
            markRead(conversationId, senderId, id)
            MessageDto(id, conversationId, senderId, text.trim(), now)
        }

    private fun JdbcTransaction.markRead(conversationId: Long, userId: Long, upToMessageId: Long?) {
        if (upToMessageId == null) return
        val row = Conversations.selectAll().where { Conversations.id eq conversationId }.single()
        val column = if (row[Conversations.buyer].value == userId) Conversations.buyerReadUpTo else Conversations.sellerReadUpTo
        if (row[column] < upToMessageId) {
            Conversations.update({ Conversations.id eq conversationId }) { it[column] = upToMessageId }
        }
    }

    private fun JdbcTransaction.conversationsFor(userId: Long, onlyId: Long? = null): List<ConversationDto> {
        var condition = (Conversations.buyer eq userId) or (Conversations.seller eq userId)
        if (onlyId != null) condition = condition and (Conversations.id eq onlyId)
        val rows = (Conversations innerJoin Listings).selectAll().where { condition }
            .orderBy(Conversations.lastMessageAt to SortOrder.DESC_NULLS_LAST, Conversations.id to SortOrder.DESC)
            .toList()
        if (rows.isEmpty()) return emptyList()
        val listingIds = rows.map { it[Listings.id].value }
        val firstPhotos = Photos.selectAll().where { (Photos.listing inList listingIds) and (Photos.position eq 0) }
            .associate { it[Photos.listing].value to "/images/${it[Photos.fileName]}" }
        val otherIds = rows.map { otherUser(it, userId) }.distinct()
        val names = Users.selectAll().where { Users.id inList otherIds }.associate { it[Users.id].value to it[Users.displayName] }

        return rows.map { row ->
            val conversationId = row[Conversations.id].value
            val readUpTo = if (row[Conversations.buyer].value == userId) row[Conversations.buyerReadUpTo] else row[Conversations.sellerReadUpTo]
            val last = Messages.selectAll().where { Messages.conversation eq conversationId }
                .orderBy(Messages.id to SortOrder.DESC).limit(1).singleOrNull()
            val unread = Messages.selectAll().where {
                (Messages.conversation eq conversationId) and (Messages.id greater readUpTo) and (Messages.sender neq userId)
            }.count().toInt()
            val other = otherUser(row, userId)
            ConversationDto(
                id = conversationId,
                listingId = row[Listings.id].value,
                listingTitle = row[Listings.title],
                listingPhotoUrl = firstPhotos[row[Listings.id].value],
                otherUserId = other,
                otherUserName = names[other].orEmpty(),
                lastMessage = last?.get(Messages.text),
                lastMessageAt = last?.get(Messages.sentAt),
                unreadCount = unread,
            )
        }
    }

    private fun otherUser(row: ResultRow, userId: Long): Long =
        if (row[Conversations.buyer].value == userId) row[Conversations.seller].value else row[Conversations.buyer].value

    private fun ResultRow.toMessage() = MessageDto(
        id = this[Messages.id].value,
        conversationId = this[Messages.conversation].value,
        senderId = this[Messages.sender].value,
        text = this[Messages.text],
        sentAt = this[Messages.sentAt],
    )
}
