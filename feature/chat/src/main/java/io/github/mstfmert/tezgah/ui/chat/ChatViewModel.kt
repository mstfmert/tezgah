package io.github.mstfmert.tezgah.ui.chat

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.data.repository.SafetyRepository
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.MessageSafety
import io.github.mstfmert.tezgah.shared.OfferStatus
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportTarget
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SafetyFlag
import io.github.mstfmert.tezgah.shared.offerStatuses
import io.github.mstfmert.tezgah.ui.ChatRoute
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A message the user sent that the server hasn't confirmed yet. */
data class PendingMessage(val clientId: String, val text: String, val failed: Boolean = false)

data class ChatUiState(
    val conversation: ConversationDto? = null,
    /** Oldest first, no duplicates. */
    val messages: List<MessageDto> = emptyList(),
    val pending: List<PendingMessage> = emptyList(),
    val draft: String = "",
    val loading: Boolean = true,
    val loadingOlder: Boolean = false,
    val reachedStart: Boolean = false,
    /** Highest message seq the other person has read, for "Seen". */
    val otherReadUpTo: Long = 0,
    /** Set while the sender is asked to confirm a message with a phone number, IBAN or ID number. */
    val confirmFlags: Set<SafetyFlag>? = null,
    @StringRes val error: Int? = null,
    /** An offer or an answer to one is on its way. */
    val offerBusy: Boolean = false,
) {
    val canSend: Boolean get() = draft.isNotBlank() && draft.trim().length <= Rules.MESSAGE_MAX && !blocked
    val blocked: Boolean get() = conversation?.let { it.blockedByMe || it.blockedMe } == true

    /** Where each offer stands, worked out from the messages loaded so far. */
    val offers: Map<String, OfferStatus> get() = offerStatuses(messages)

    /** The buyer can make an offer while the listing is for sale and the seller takes offers. */
    val canOffer: Boolean get() = conversation?.let {
        !it.isSeller && it.listingNegotiable && !blocked &&
            (it.listingStatus == ListingStatus.ACTIVE || it.listingStatus == ListingStatus.RESERVED) &&
            // Once the seller has said yes, the deal is agreed: no more offers.
            OfferStatus.ACCEPTED !in offers.values
    } == true

    /** True until the buyer has written anything: quick questions help them start. */
    val showQuickReplies: Boolean get() {
        val c = conversation ?: return false
        val sellerId = c.otherUser.id
        return !c.isSeller && !blocked && pending.isEmpty() && messages.none { it.senderId != null && it.senderId != sellerId }
    }
}

/** Merges messages by id and keeps them in sequence order, so REST pages and pushed events never duplicate. */
internal fun List<MessageDto>.mergedWith(more: List<MessageDto>): List<MessageDto> =
    (this + more).associateBy { it.id }.values.sortedBy { it.seq }

sealed interface ChatEventUi {
    data class Message(@StringRes val text: Int) : ChatEventUi
}

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val chats: ChatRepository,
    private val safety: SafetyRepository,
) : ViewModel() {
    private val route = savedState.toRoute<ChatRoute>()
    private val conversationId = route.conversationId

    /** Came from "Make an offer" on the listing: the offer sheet opens once the chat has loaded. */
    val openOfferOnStart: Boolean = route.offer

    // A half-written message survives the process being killed in the background.
    private val _state = MutableStateFlow(ChatUiState(draft = savedState[KEY_DRAFT] ?: ""))
    val state: StateFlow<ChatUiState> = _state.asStateFlow()
    private val _events = Channel<ChatEventUi>(Channel.BUFFERED)
    val events: Flow<ChatEventUi> = _events.receiveAsFlow()
    private var lastMarkedRead = 0L
    var currentUserId: String = ""

    init {
        viewModelScope.launch { _state.map { it.draft }.distinctUntilChanged().collect { savedState[KEY_DRAFT] = it } }
        viewModelScope.launch {
            chats.events.collect { event ->
                when (event) {
                    is ChatEvent.NewMessage -> if (event.message.conversationId == conversationId) {
                        _state.update { s ->
                            s.copy(
                                messages = s.messages.mergedWith(listOf(event.message)),
                                pending = s.pending.filterNot { it.clientId == event.message.clientMessageId },
                            )
                        }
                        markRead()
                        // A system message may mean the listing changed: refresh the header.
                        if (event.message.senderId == null) refreshConversation()
                    }

                    is ChatEvent.Read -> if (event.conversationId == conversationId && event.userId != currentUserId) {
                        _state.update { it.copy(otherReadUpTo = maxOf(it.otherReadUpTo, event.upToSeq)) }
                    }
                }
            }
        }
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val conversation = chats.conversation(conversationId)
                val latest = chats.messages(conversationId)
                _state.update {
                    it.copy(
                        conversation = conversation,
                        messages = it.messages.mergedWith(latest),
                        loading = false,
                        reachedStart = latest.size < ChatRepository.PAGE_SIZE,
                    )
                }
                markRead()
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }

    /** Back in view: fetch anything missed while the socket was down. */
    fun onResume() {
        val last = _state.value.messages.lastOrNull()?.seq ?: return
        viewModelScope.launch {
            runCatching { chats.messagesAfter(conversationId, last) }.onSuccess { newer ->
                if (newer.isNotEmpty()) {
                    _state.update { it.copy(messages = it.messages.mergedWith(newer)) }
                    markRead()
                }
            }
        }
    }

    private fun refreshConversation() {
        viewModelScope.launch { runCatching { chats.conversation(conversationId) }.onSuccess { c -> _state.update { it.copy(conversation = c) } } }
    }

    private fun markRead() {
        val last = _state.value.messages.lastOrNull()?.seq ?: return
        if (last <= lastMarkedRead) return
        lastMarkedRead = last
        viewModelScope.launch { runCatching { chats.markRead(conversationId, last) } }
    }

    fun loadOlder() {
        val s = _state.value
        val oldest = s.messages.firstOrNull() ?: return
        if (s.loadingOlder || s.reachedStart) return
        _state.update { it.copy(loadingOlder = true) }
        viewModelScope.launch {
            try {
                val older = chats.messages(conversationId, beforeSeq = oldest.seq)
                _state.update {
                    it.copy(messages = it.messages.mergedWith(older), loadingOlder = false, reachedStart = older.size < ChatRepository.PAGE_SIZE)
                }
            } catch (_: Exception) {
                _state.update { it.copy(loadingOlder = false) }
            }
        }
    }

    fun setDraft(text: String) = _state.update { it.copy(draft = text.take(Rules.MESSAGE_MAX), error = null) }

    /** Phone numbers, IBANs and ID numbers make the sender confirm first: the app's last chance to stop a scam. */
    fun send() {
        val s = _state.value
        if (!s.canSend) return
        val flags = MessageSafety.analyze(s.draft)
        if (MessageSafety.needsSenderConfirmation(flags)) {
            _state.update { it.copy(confirmFlags = flags) }
            return
        }
        sendNow()
    }

    fun confirmSend() {
        _state.update { it.copy(confirmFlags = null) }
        sendNow()
    }

    fun cancelSend() = _state.update { it.copy(confirmFlags = null) }

    private fun sendNow() {
        val text = _state.value.draft.trim()
        if (text.isEmpty()) return
        val pending = PendingMessage(ChatRepository.newClientId(), text)
        _state.update { it.copy(draft = "", pending = it.pending + pending) }
        deliver(pending)
    }

    fun retry(pending: PendingMessage) {
        _state.update { s -> s.copy(pending = s.pending.map { if (it.clientId == pending.clientId) it.copy(failed = false) else it }) }
        deliver(pending)
    }

    fun discard(pending: PendingMessage) = _state.update { s -> s.copy(pending = s.pending.filterNot { it.clientId == pending.clientId }) }

    private fun deliver(pending: PendingMessage) {
        viewModelScope.launch {
            try {
                // The same client id on a retry means the server never stores the message twice.
                val sent = chats.send(conversationId, pending.text, pending.clientId)
                _state.update { s ->
                    s.copy(messages = s.messages.mergedWith(listOf(sent)), pending = s.pending.filterNot { it.clientId == pending.clientId })
                }
            } catch (e: Exception) {
                _state.update { s ->
                    s.copy(
                        pending = s.pending.map { if (it.clientId == pending.clientId) it.copy(failed = true) else it },
                        error = e.messageRes(),
                    )
                }
            }
        }
    }

    fun makeOffer(amountKurus: Long, onDone: () -> Unit) {
        if (_state.value.offerBusy) return
        _state.update { it.copy(offerBusy = true) }
        viewModelScope.launch {
            try {
                val offer = chats.offer(conversationId, amountKurus)
                _state.update { it.copy(messages = it.messages.mergedWith(listOf(offer)), offerBusy = false) }
                onDone()
            } catch (e: Exception) {
                _state.update { it.copy(offerBusy = false) }
                _events.send(ChatEventUi.Message(e.messageRes()))
            }
        }
    }

    fun answerOffer(offerId: String, accept: Boolean) {
        if (_state.value.offerBusy) return
        _state.update { it.copy(offerBusy = true) }
        viewModelScope.launch {
            try {
                val answer = chats.respond(conversationId, offerId, accept)
                _state.update { it.copy(messages = it.messages.mergedWith(listOf(answer)), offerBusy = false) }
                if (accept) _events.send(ChatEventUi.Message(R.string.offer_accepted_hint))
            } catch (e: Exception) {
                _state.update { it.copy(offerBusy = false) }
                // Someone else's answer or a newer offer may have arrived: catch up.
                onResume()
                _events.send(ChatEventUi.Message(e.messageRes()))
            }
        }
    }

    fun useQuickReply(text: String) = setDraft(text)

    fun block() = act(R.string.user_blocked) {
        val other = _state.value.conversation?.otherUser ?: return@act
        safety.block(other.id)
        refreshConversation()
    }

    fun unblock() = act(R.string.user_unblocked) {
        val other = _state.value.conversation?.otherUser ?: return@act
        safety.unblock(other.id)
        refreshConversation()
    }

    fun reportUser(reason: ReportReason, details: String) = act(R.string.report_thanks) {
        val other = _state.value.conversation?.otherUser ?: return@act
        safety.report(ReportTarget.USER, other.id, reason, details)
    }

    fun reportMessage(messageId: String, reason: ReportReason, details: String) = act(R.string.report_thanks) {
        safety.report(ReportTarget.MESSAGE, messageId, reason, details)
    }

    private fun act(@StringRes success: Int, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                _events.send(ChatEventUi.Message(success))
            } catch (e: Exception) {
                _events.send(ChatEventUi.Message(e.messageRes()))
            }
        }
    }
}

private const val KEY_DRAFT = "draft"
