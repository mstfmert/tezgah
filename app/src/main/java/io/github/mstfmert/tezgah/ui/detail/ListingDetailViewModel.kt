package io.github.mstfmert.tezgah.ui.detail

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.ui.ListingRoute
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DetailUiState(
    val listing: ListingDto? = null,
    val loading: Boolean = true,
    @StringRes val error: Int? = null,
    val busy: Boolean = false,
)

sealed interface DetailEvent {
    data class OpenChat(val conversation: ConversationDto) : DetailEvent
    data object Deleted : DetailEvent
    data class Message(@StringRes val text: Int) : DetailEvent
}

@HiltViewModel
class ListingDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val listings: ListingRepository,
    private val chats: ChatRepository,
) : ViewModel() {
    private val id = savedState.toRoute<ListingRoute>().id
    private val _state = MutableStateFlow(DetailUiState())
    val state: StateFlow<DetailUiState> = _state.asStateFlow()
    private val _events = Channel<DetailEvent>(Channel.BUFFERED)
    val events: Flow<DetailEvent> = _events.receiveAsFlow()

    init {
        load()
        // A listing opened right after publishing gets its photos once the upload finishes.
        viewModelScope.launch {
            listings.feedChanges.collect {
                runCatching { listings.listing(id) }.onSuccess { fresh -> _state.update { it.copy(listing = fresh) } }
            }
        }
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                _state.update { it.copy(listing = listings.listing(id), loading = false) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }

    fun toggleFavorite() {
        val listing = _state.value.listing ?: return
        val target = !listing.isFavorite
        _state.update { it.copy(listing = listing.copy(isFavorite = target)) }
        viewModelScope.launch {
            try {
                listings.setFavorite(listing.id, target)
            } catch (e: Exception) {
                _state.update { it.copy(listing = it.listing?.copy(isFavorite = !target)) }
                _events.send(DetailEvent.Message(e.messageRes()))
            }
        }
    }

    fun messageSeller() = busy {
        _events.send(DetailEvent.OpenChat(chats.start(id)))
    }

    fun markSold() = busy {
        _state.update { it.copy(listing = listings.markSold(id)) }
    }

    fun delete() = busy {
        listings.delete(id)
        _events.send(DetailEvent.Deleted)
    }

    private fun busy(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _events.send(DetailEvent.Message(e.messageRes()))
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}
