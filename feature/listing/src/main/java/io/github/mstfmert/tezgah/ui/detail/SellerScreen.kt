package io.github.mstfmert.tezgah.ui.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.ui.SellerRoute
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.BackTopBar
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ListingCard
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.messageRes
import io.github.mstfmert.tezgah.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SellerUiState(val listings: List<ListingDto>? = null, @StringRes val error: Int? = null)

@HiltViewModel
class SellerViewModel @Inject constructor(savedState: SavedStateHandle, private val listings: ListingRepository) : ViewModel() {
    private val userId = savedState.toRoute<SellerRoute>().userId
    private val _state = MutableStateFlow(SellerUiState())
    val state: StateFlow<SellerUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        _state.value = SellerUiState()
        viewModelScope.launch {
            _state.value = try {
                SellerUiState(listings = listings.sellerListings(userId))
            } catch (e: Exception) {
                SellerUiState(error = e.messageRes())
            }
        }
    }
}

@Composable
fun SellerScreen(
    name: String,
    onBack: () -> Unit,
    onOpenListing: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SellerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(modifier = modifier, topBar = { BackTopBar(title = "", onBack = onBack) }) { padding ->
        val items = state.listings
        when {
            state.error != null -> ErrorState(state.error!!, onRetry = viewModel::load, modifier = Modifier.padding(padding))

            items == null -> FullScreenLoading(Modifier.padding(padding))

            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(160.dp),
                contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = padding.calculateTopPadding(), bottom = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(bottom = Spacing.lg)) {
                        Avatar(name, size = 80.dp)
                        Spacer(Modifier.height(Spacing.md))
                        Text(name, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            pluralStringResource(R.plurals.active_listings_count, items.size, items.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        MessageState(Icons.Outlined.Inventory2, stringResource(R.string.seller_no_listings), modifier = Modifier.height(280.dp))
                    }
                }
                items(items, key = { it.id }) { listing ->
                    ListingCard(listing, onClick = { onOpenListing(listing.id) }, onToggleFavorite = null)
                }
            }
        }
    }
}
