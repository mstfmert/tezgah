package io.github.mstfmert.tezgah.ui.chat

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.ChatRoute
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ChatUiState(
    /** Oldest first, no duplicates. */
    val messages: List<MessageDto> = emptyList(),
    val draft: String = "",
    val loading: Boolean = true,
    val sending: Boolean = false,
    val loadingOlder: Boolean = false,
    val reachedStart: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val canSend: Boolean get() = !sending && draft.isNotBlank() && draft.trim().length <= Rules.MESSAGE_MAX
}

/** Merges messages by id and keeps them in order, so REST pages and pushed events never duplicate. */
internal fun List<MessageDto>.mergedWith(more: List<MessageDto>): List<MessageDto> =
    (this + more).associateBy { it.id }.values.sortedBy { it.id }

@HiltViewModel
class ChatViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val chats: ChatRepository,
) : ViewModel() {
    private val conversationId = savedState.toRoute<ChatRoute>().conversationId
    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            chats.events.collect { event ->
                if (event is ChatEvent.NewMessage && event.message.conversationId == conversationId) {
                    _state.update { it.copy(messages = it.messages.mergedWith(listOf(event.message))) }
                }
            }
        }
        load()
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val latest = chats.messages(conversationId)
                _state.update {
                    it.copy(
                        messages = it.messages.mergedWith(latest),
                        loading = false,
                        reachedStart = latest.size < ChatRepository.PAGE_SIZE,
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }

    fun loadOlder() {
        val s = _state.value
        val oldest = s.messages.firstOrNull() ?: return
        if (s.loadingOlder || s.reachedStart) return
        _state.update { it.copy(loadingOlder = true) }
        viewModelScope.launch {
            try {
                val older = chats.messages(conversationId, beforeId = oldest.id)
                _state.update {
                    it.copy(messages = it.messages.mergedWith(older), loadingOlder = false, reachedStart = older.size < ChatRepository.PAGE_SIZE)
                }
            } catch (_: Exception) {
                _state.update { it.copy(loadingOlder = false) }
            }
        }
    }

    fun setDraft(text: String) = _state.update { it.copy(draft = text, error = null) }

    fun send() {
        val s = _state.value
        if (!s.canSend) return
        val text = s.draft.trim()
        _state.update { it.copy(sending = true, draft = "") }
        viewModelScope.launch {
            try {
                val sent = chats.send(conversationId, text)
                _state.update { it.copy(messages = it.messages.mergedWith(listOf(sent)), sending = false) }
            } catch (e: Exception) {
                // Give the text back so nothing the user typed is lost.
                _state.update { it.copy(sending = false, draft = text, error = e.messageRes()) }
            }
        }
    }
}
