package io.github.mstfmert.tezgah.ui.chat

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConversationsUiState(
    val conversations: List<ConversationDto> = emptyList(),
    val loading: Boolean = true,
    @StringRes val error: Int? = null,
)

@HiltViewModel
class ConversationsViewModel @Inject constructor(private val chats: ChatRepository) : ViewModel() {
    private val _state = MutableStateFlow(ConversationsUiState())
    val state: StateFlow<ConversationsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    init {
        // Any pushed message can change ordering, previews and unread counts, so reload the list.
        viewModelScope.launch { chats.events.collect { refresh() } }
    }

    fun refresh() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                _state.update { it.copy(conversations = chats.conversations(), loading = false, error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }
}
