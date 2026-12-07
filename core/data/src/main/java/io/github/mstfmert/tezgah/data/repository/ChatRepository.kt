package io.github.mstfmert.tezgah.data.repository

import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.MessageDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import java.util.UUID

class ChatRepository(
    private val api: TezgahApi,
    session: SessionStore,
    scope: CoroutineScope,
) {
    /**
     * One WebSocket per signed-in user, shared by every screen that listens and closed
     * five seconds after the last one stops.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val events: SharedFlow<ChatEvent> = session.session
        .map { it?.userId }
        .distinctUntilChanged()
        .flatMapLatest { userId -> if (userId == null) emptyFlow() else api.chatEvents() }
        .shareIn(scope, SharingStarted.WhileSubscribed(5_000))

    suspend fun conversations(): List<ConversationDto> = api.conversations()

    suspend fun conversation(id: String): ConversationDto = api.conversation(id)

    suspend fun start(listingId: String): ConversationDto = api.startConversation(listingId)

    /** The newest page, or the page before [beforeSeq] when scrolling up. */
    suspend fun messages(conversationId: String, beforeSeq: Long? = null): List<MessageDto> =
        api.messages(conversationId, beforeSeq = beforeSeq, limit = PAGE_SIZE)

    /** Messages missed while disconnected. */
    suspend fun messagesAfter(conversationId: String, afterSeq: Long): List<MessageDto> =
        api.messages(conversationId, afterSeq = afterSeq, limit = 100)

    /** A retry with the same [clientMessageId] never creates a second message. */
    suspend fun send(conversationId: String, text: String, clientMessageId: String = newClientId()): MessageDto =
        api.sendMessage(conversationId, text.trim(), clientMessageId)

    suspend fun markRead(conversationId: String, upToSeq: Long) = api.markRead(conversationId, upToSeq)

    /** Like [send], a retry with the same [clientMessageId] never creates a second offer. */
    suspend fun offer(conversationId: String, amountKurus: Long, clientMessageId: String = newClientId()): MessageDto =
        api.sendOffer(conversationId, amountKurus, clientMessageId)

    suspend fun respond(conversationId: String, offerId: String, accept: Boolean): MessageDto =
        api.respondOffer(conversationId, offerId, accept)

    companion object {
        const val PAGE_SIZE = 50
        fun newClientId(): String = UUID.randomUUID().toString()
    }
}
