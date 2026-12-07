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

    suspend fun start(listingId: Long): ConversationDto = api.startConversation(listingId)

    suspend fun messages(conversationId: Long, beforeId: Long? = null): List<MessageDto> =
        api.messages(conversationId, beforeId, PAGE_SIZE)

    suspend fun send(conversationId: Long, text: String): MessageDto = api.sendMessage(conversationId, text.trim())

    companion object {
        const val PAGE_SIZE = 50
    }
}
