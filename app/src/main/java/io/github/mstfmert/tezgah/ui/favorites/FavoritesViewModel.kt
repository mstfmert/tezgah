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
    val items: List<ListingDto> = emptyList(),
    val loading: Boolean = true,
    @StringRes val error: Int? = null,
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(private val listings: ListingRepository) : ViewModel() {
    private val _state = MutableStateFlow(FavoritesUiState())
    val state: StateFlow<FavoritesUiState> = _state.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(items = listings.favorites(), loading = false, error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }

    /** Removing is instant; if the server refuses, the item comes back. */
    fun remove(listing: ListingDto) {
        val before = _state.value.items
        _state.update { it.copy(items = before - listing) }
        viewModelScope.launch {
            try {
                listings.setFavorite(listing.id, false)
            } catch (e: Exception) {
                _state.update { it.copy(items = before, error = e.messageRes()) }
            }
        }
    }
}
