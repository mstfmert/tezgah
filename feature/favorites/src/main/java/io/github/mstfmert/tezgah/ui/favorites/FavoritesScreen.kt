package io.github.mstfmert.tezgah.ui.favorites

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ListingCard
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.ScreenTitle
import io.github.mstfmert.tezgah.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoritesScreen(onOpenListing: (String) -> Unit, modifier: Modifier = Modifier, viewModel: FavoritesViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Favorites change from other screens; reload whenever the tab comes back into view.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.load() }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle(stringResource(R.string.nav_favorites))
        val items = state.items
        when {
            items == null && state.error != null -> ErrorState(state.error!!, onRetry = viewModel::load)

            items == null -> FullScreenLoading()

            items.isEmpty() -> MessageState(
                Icons.Outlined.FavoriteBorder,
                stringResource(R.string.no_favorites_title),
                body = stringResource(R.string.no_favorites_body),
            )

            else -> PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = viewModel::load) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(160.dp),
                    contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items, key = { it.id }) { listing ->
                        ListingCard(listing, onClick = { onOpenListing(listing.id) }, onToggleFavorite = { viewModel.remove(listing) })
                    }
                }
            }
        }
    }
}
