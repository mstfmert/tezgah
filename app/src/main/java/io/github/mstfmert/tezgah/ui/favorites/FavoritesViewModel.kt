package io.github.mstfmert.tezgah.ui.favorites

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FavoritesUiState(
    val items: List<ListingDto>? = null,
    val refreshing: Boolean = false,
    @StringRes val error: Int? = null,
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(private val listings: ListingRepository) : ViewModel() {
    private val _state = MutableStateFlow(FavoritesUiState())
    val state: StateFlow<FavoritesUiState> = _state.asStateFlow()

    fun load() {
        _state.update { it.copy(refreshing = it.items != null, error = null) }
        viewModelScope.launch {
            try {
                _state.update { it.copy(items = listings.favorites(), refreshing = false) }
            } catch (e: Exception) {
                _state.update { it.copy(refreshing = false, error = e.messageRes()) }
            }
        }
    }

    /** Removing a heart here hides the card at once and brings it back if the server says no. */
    fun remove(listing: ListingDto) {
        val before = _state.value.items
        _state.update { s -> s.copy(items = s.items?.filterNot { it.id == listing.id }) }
        viewModelScope.launch {
            try {
                listings.setFavorite(listing.id, false)
            } catch (e: Exception) {
                _state.update { it.copy(items = before, error = e.messageRes()) }
            }
        }
    }
}
