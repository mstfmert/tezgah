package io.github.mstfmert.tezgah.ui.chat

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConversationsUiState(
    val conversations: List<ConversationDto>? = null,
    val refreshing: Boolean = false,
    @StringRes val error: Int? = null,
)

@HiltViewModel
class ConversationsViewModel @Inject constructor(private val chats: ChatRepository) : ViewModel() {
    private val _state = MutableStateFlow(ConversationsUiState())
    val state: StateFlow<ConversationsUiState> = _state.asStateFlow()

    init {
        load()
        // New messages and read receipts change previews and unread counts; a burst triggers one reload.
        @OptIn(FlowPreview::class)
        viewModelScope.launch { chats.events.debounce(400).collect { load(quiet = true) } }
    }

    fun load(quiet: Boolean = false) {
        if (!quiet) _state.update { it.copy(refreshing = it.conversations != null, error = null) }
        viewModelScope.launch {
            try {
                val list = chats.conversations()
                _state.update { it.copy(conversations = list, refreshing = false, error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(refreshing = false, error = if (it.conversations == null) e.messageRes() else null) }
            }
        }
    }

    /** Called when the screen comes back into view, so unread counts are fresh after reading a chat. */
    fun onResume() = load(quiet = true)
}
