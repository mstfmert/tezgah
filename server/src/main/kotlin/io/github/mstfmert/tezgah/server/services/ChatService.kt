package io.github.mstfmert.tezgah.server.services

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.chat.ChatHub
import io.github.mstfmert.tezgah.server.db.Chats
import io.github.mstfmert.tezgah.server.db.ConversationRow
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.Safety
import io.github.mstfmert.tezgah.server.db.Tx
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.server.throwIfAny
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.MessageKind
import io.github.mstfmert.tezgah.shared.MessageSafety
import io.github.mstfmert.tezgah.shared.OfferStatus
import io.github.mstfmert.tezgah.shared.offerStatuses
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SafetyFlag
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.SendOfferRequest
import io.github.mstfmert.tezgah.shared.SystemMessageCode
import io.github.mstfmert.tezgah.server.push.PushNotifier
import java.time.Clock
import java.util.UUID

/** A message to push to its conversation's participants once the transaction has committed. */
class Outgoing(val participants: List<UUID>, val message: MessageDto)

class ChatService(
    private val db: Database,
    private val chats: Chats,
    private val listings: Listings,
    private val users: Users,
    private val safety: Safety,
    private val hub: ChatHub,
    private val clock: Clock,
    private val pushes: PushNotifier = PushNotifier(hub),
) {
    suspend fun start(buyerId: UUID, listingId: UUID): ConversationDto {
        val created = db.tx {
            chats.findByListingAndBuyer(this, listingId, buyerId)?.let { return@tx it to null }
            val listing = listings.row(this, listingId)
            if (listing == null || listing.deleted || listing.status == ListingStatus.UNDER_REVIEW) throw ApiException.notFound("Listing")
            if (listing.sellerId == buyerId) throw ApiException.badRequest("You can't message yourself")
            if (listing.status != ListingStatus.ACTIVE && listing.status != ListingStatus.RESERVED) throw ApiException.conflict("listing_not_active", "This listing is no longer for sale")
            if (safety.isBlockedEitherWay(this, buyerId, listing.sellerId)) throw ApiException.forbidden("You can't message this user")
            val (row, tips) = chats.create(this, listingId, buyerId, listing.sellerId, clock.millis())
            row to tips
        }
        val (row, tips) = created
        // The seller sees the new conversation appear; the safety tips arrive as its first message.
        tips?.let { hub.send(row.participants, ChatEvent.NewMessage(it)) }
        return db.read { chats.dto(this, row.id, buyerId) } ?: throw ApiException.notFound("Conversation")
    }

    suspend fun list(userId: UUID): List<ConversationDto> = db.read { chats.list(this, userId) }

    suspend fun get(userId: UUID, conversationId: UUID): ConversationDto = db.read {
        member(this, conversationId, userId)
        chats.dto(this, conversationId, userId)
    } ?: throw ApiException.notFound("Conversation")

    suspend fun messages(userId: UUID, conversationId: UUID, afterSeq: Long?, beforeSeq: Long?, limit: Int): List<MessageDto> = db.read {
        val conversation = member(this, conversationId, userId)
        chats.messages(this, conversation, afterSeq, beforeSeq, limit)
    }

    suspend fun send(userId: UUID, conversationId: UUID, request: SendMessageRequest): MessageDto {
        Rules.validateMessage(request.text).throwIfAny()
        val clientId = request.clientMessageId.trim()
        if (clientId.isEmpty() || clientId.length > 64) throw ApiException.badRequest("Invalid clientMessageId")
        val text = request.text.trim()
        val flags = MessageSafety.analyze(text)

        val (message, participants, isNew) = db.tx {
            // Locking the conversation row serializes senders, so sequence numbers never collide and
            // a retried send with the same clientMessageId finds the first one.
            val conversation = chats.find(this, conversationId, forUpdate = true)
                ?.takeIf { userId in it.participants } ?: throw ApiException.notFound("Conversation")
            chats.findByClientId(this, conversation, userId, clientId)?.let { return@tx Triple(it, conversation.participants, false) }
            if (safety.isBlockedEitherWay(this, userId, conversation.other(userId))) {
                throw ApiException.forbidden("You can't message this user")
            }
            if (SafetyFlag.EXTERNAL_LINK in flags) {
                val createdAt = users.createdAt(this, userId) ?: throw ApiException.unauthorized()
                if (clock.millis() - createdAt < NEW_ACCOUNT_LINK_BLOCK_MILLIS) {
                    throw ApiException.unprocessable("links_restricted", "New accounts can't send links for the first 24 hours")
                }
            }
            pushes.queue(this, conversation.other(userId), conversation.id, userId, clock.millis())
            Triple(chats.appendText(this, conversation, userId, text, flags, clientId, clock.millis()), conversation.participants, true)
        }
        if (isNew) hub.send(participants, ChatEvent.NewMessage(message))
        return message
    }

    /** The buyer proposes a price. A newer offer replaces their pending one. */
    suspend fun offer(userId: UUID, conversationId: UUID, request: SendOfferRequest): MessageDto {
        val clientId = request.clientMessageId.trim()
        if (clientId.isEmpty() || clientId.length > 64) throw ApiException.badRequest("Invalid clientMessageId")

        val (message, participants, isNew) = db.tx {
            val conversation = chats.find(this, conversationId, forUpdate = true)
                ?.takeIf { userId in it.participants } ?: throw ApiException.notFound("Conversation")
            chats.findByClientId(this, conversation, userId, clientId)?.let { return@tx Triple(it, conversation.participants, false) }
            if (userId != conversation.buyerId) throw ApiException.forbidden("Only the buyer can make an offer")
            if (safety.isBlockedEitherWay(this, userId, conversation.sellerId)) throw ApiException.forbidden("You can't message this user")
            val listing = listings.row(this, conversation.listingId)
            if (listing == null || listing.deleted || (listing.status != ListingStatus.ACTIVE && listing.status != ListingStatus.RESERVED)) {
                throw ApiException.conflict("listing_not_active", "This listing is no longer for sale")
            }
            if (!listing.negotiable) throw ApiException.conflict("fixed_price", "The seller doesn't take offers on this listing")
            Rules.validateOffer(request.amountKurus, listing.priceKurus).throwIfAny()
            pushes.queue(this, conversation.other(userId), conversation.id, userId, clock.millis())
            Triple(chats.appendOffer(this, conversation, userId, request.amountKurus, clientId, clock.millis()), conversation.participants, true)
        }
        if (isNew) hub.send(participants, ChatEvent.NewMessage(message))
        return message
    }

    /** The seller accepts or declines a pending offer. Each offer gets one answer. */
    suspend fun respond(userId: UUID, conversationId: UUID, offerId: UUID, accept: Boolean): MessageDto {
        val (answer, participants) = db.tx {
            val conversation = chats.find(this, conversationId, forUpdate = true)
                ?.takeIf { userId in it.participants } ?: throw ApiException.notFound("Conversation")
            if (userId != conversation.sellerId) throw ApiException.forbidden("Only the seller can answer an offer")
            val history = chats.offerHistory(this, conversation)
            val offer = history.firstOrNull { it.id == offerId.toString() && it.kind == MessageKind.OFFER }
                ?: throw ApiException.notFound("Offer")
            if (offerStatuses(history)[offer.id] != OfferStatus.PENDING) {
                throw ApiException.conflict("offer_closed", "This offer has already been answered or replaced")
            }
            pushes.queue(this, conversation.other(userId), conversation.id, userId, clock.millis())
            chats.appendOfferAnswer(this, conversation, offer, accept, clock.millis()) to conversation.participants
        }
        hub.send(participants, ChatEvent.NewMessage(answer))
        return answer
    }

    suspend fun markRead(userId: UUID, conversationId: UUID, upToSeq: Long) {
        val participants = db.tx {
            val conversation = member(this, conversationId, userId)
            if (chats.markRead(this, conversation, userId, upToSeq)) conversation.participants else null
        }
        participants?.let { hub.send(it, ChatEvent.Read(conversationId.toString(), userId.toString(), upToSeq)) }
    }

    /** Writes a system message into every conversation about a listing (sold, price change, removed). */
    fun announce(tx: Tx, listingId: UUID, code: SystemMessageCode): List<Outgoing> =
        chats.idsForListing(tx, listingId).mapNotNull { id ->
            val conversation = chats.find(tx, id, forUpdate = true) ?: return@mapNotNull null
            Outgoing(conversation.participants, chats.appendSystem(tx, id, code, clock.millis()))
        }

    suspend fun push(outgoing: List<Outgoing>) {
        for (item in outgoing) hub.send(item.participants, ChatEvent.NewMessage(item.message))
    }

    private fun member(tx: Tx, conversationId: UUID, userId: UUID): ConversationRow =
        chats.find(tx, conversationId)?.takeIf { userId in it.participants } ?: throw ApiException.notFound("Conversation")

    companion object {
        const val NEW_ACCOUNT_LINK_BLOCK_MILLIS = 24 * 60 * 60 * 1000L
    }
}
