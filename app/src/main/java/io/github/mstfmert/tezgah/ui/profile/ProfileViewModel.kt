package io.github.mstfmert.tezgah.ui.profile

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.session.Session
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ProfileUiState(
    val listings: List<ListingDto>? = null,
    @StringRes val error: Int? = null,
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val listings: ListingRepository,
) : ViewModel() {
    val session: StateFlow<Session?> = auth.session.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val uploading: StateFlow<Set<String>> = listings.uploading.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    init {
        // The screen also reloads whenever the tab comes back into view (ON_RESUME).
        viewModelScope.launch { listings.feedChanges.collect { load() } }
    }

    fun load() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(listings = listings.myListings(), error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.messageRes()) }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}
