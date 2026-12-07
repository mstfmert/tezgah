package io.github.mstfmert.tezgah.ui.detail

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ChatRepository
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.repository.RecentlyViewed
import io.github.mstfmert.tezgah.data.repository.SafetyRepository
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportTarget
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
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
    val uploading: Boolean = false,
    /** Other listings in the same category, for a shelf under the description. */
    val similar: List<ListingDto> = emptyList(),
)

sealed interface DetailEvent {
    data class OpenChat(val conversationId: String, val offer: Boolean = false) : DetailEvent
    data object Deleted : DetailEvent
    data class Message(@StringRes val text: Int) : DetailEvent
}

@HiltViewModel
class ListingDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val listings: ListingRepository,
    private val chats: ChatRepository,
    private val safety: SafetyRepository,
    catalogs: CatalogRepository,
    private val recentlyViewed: RecentlyViewed,
) : ViewModel() {
    private val id = savedState.toRoute<ListingRoute>().id
    val catalog: StateFlow<CatalogDto> = catalogs.catalog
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
        viewModelScope.launch { listings.uploading.collect { ids -> _state.update { it.copy(uploading = id in ids) } } }
    }

    fun load() {
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val listing = listings.listing(id)
                _state.update { it.copy(listing = listing, loading = false) }
                loadSimilar(listing)
            } catch (e: Exception) {
                // Gone for good: drop it from "Recently viewed" too.
                if ((e as? ApiError)?.status == 404) recentlyViewed.remove(id)
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }

    fun recordView(listing: ListingDto) {
        viewModelScope.launch { runCatching { recentlyViewed.record(listing) } }
    }

    private fun loadSimilar(listing: ListingDto) = viewModelScope.launch {
        // A shelf is a nice extra: if it fails, the page simply doesn't show it.
        suspend fun around(categoryId: String) = runCatching { listings.preview(ListingQuery(categoryId = categoryId), SIMILAR + 1) }
            .getOrDefault(emptyList())
            .filter { it.id != listing.id }
        var similar = around(listing.categoryId)
        // A quiet subcategory borrows from its department, so the shelf isn't one lonely card.
        val parent = catalog.value.category(listing.categoryId)?.parentId
        if (similar.size < MIN_SIMILAR && parent != null) similar = (similar + around(parent)).distinctBy { it.id }
        _state.update { it.copy(similar = similar.take(SIMILAR)) }
    }

    /** Holds the item for one buyer without taking it off the feed; releasing makes it plain active again. */
    fun setReserved(reserved: Boolean) = busy {
        val status = if (reserved) ListingStatus.RESERVED else ListingStatus.ACTIVE
        _state.update { it.copy(listing = listings.update(id, UpdateListingRequest(status = status))) }
        _events.send(DetailEvent.Message(if (reserved) R.string.marked_reserved else R.string.reservation_released))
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

    fun messageSeller(offer: Boolean = false) = busy {
        _events.send(DetailEvent.OpenChat(chats.start(id).id, offer))
    }

    fun markSold() = busy {
        _state.update { it.copy(listing = listings.markSold(id)) }
        _events.send(DetailEvent.Message(R.string.marked_sold))
    }

    fun reactivate() = busy {
        _state.update { it.copy(listing = listings.update(id, UpdateListingRequest(status = ListingStatus.ACTIVE))) }
    }

    /** Buyers already talking to the seller get a system message about the new price. */
    fun changePrice(kurus: Long) = busy {
        _state.update { it.copy(listing = listings.update(id, UpdateListingRequest(priceKurus = kurus))) }
        _events.send(DetailEvent.Message(R.string.price_updated))
    }

    fun delete() = busy {
        listings.delete(id)
        _events.send(DetailEvent.Deleted)
    }

    fun report(reason: ReportReason, details: String) = busy {
        safety.report(ReportTarget.LISTING, id, reason, details)
        _events.send(DetailEvent.Message(R.string.report_thanks))
    }

    fun blockSeller() = busy {
        val seller = _state.value.listing?.seller ?: return@busy
        safety.block(seller.id)
        _events.send(DetailEvent.Message(R.string.user_blocked))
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

    private companion object {
        const val SIMILAR = 10
        const val MIN_SIMILAR = 3
    }
}
