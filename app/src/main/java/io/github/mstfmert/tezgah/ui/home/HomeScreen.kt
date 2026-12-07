package io.github.mstfmert.tezgah.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ListingCard
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.messageRes

@Composable
fun HomeScreen(onOpenListing: (Long) -> Unit, viewModel: HomeViewModel = hiltViewModel()) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val items = viewModel.feed.collectAsLazyPagingItems()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    var showFilters by rememberSaveable { mutableStateOf(false) }
    val gridState = rememberLazyGridState()

    LaunchedEffect(Unit) {
        viewModel.errors.collect { snackbar.showSnackbar(context.getString(it)) }
    }
    val needsRefresh by viewModel.needsRefresh.collectAsStateWithLifecycle()
    LaunchedEffect(needsRefresh) {
        if (needsRefresh) {
            items.refresh()
            viewModel.refreshHandled()
        }
    }
    // A new query starts from the top.
    LaunchedEffect(query.cacheKey) { gridState.scrollToItem(0) }

    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query.text,
                    onValueChange = viewModel::setText,
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.text.isNotEmpty()) {
                            IconButton(onClick = { viewModel.setText("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.clear_search))
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.weight(1f),
                )
                val activeFilters = listOf(query.city.isNotBlank(), query.minPriceKurus != null, query.maxPriceKurus != null, query.sort != ListingQuery().sort).count { it }
                BadgedBox(badge = { if (activeFilters > 0) Badge { Text("$activeFilters") } }, modifier = Modifier.padding(start = 8.dp)) {
                    FilledTonalIconButton(onClick = { showFilters = true }) {
                        Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.filters))
                    }
                }
            }

            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = query.category == null, onClick = { viewModel.setCategory(null) }, label = { Text(stringResource(R.string.all_categories)) })
                }
                items(Category.entries) { category ->
                    FilterChip(
                        selected = query.category == category,
                        onClick = { viewModel.setCategory(if (query.category == category) null else category) },
                        label = { Text(stringResource(category.label)) },
                    )
                }
            }

            val refresh = items.loadState.refresh
            PullToRefreshBox(
                isRefreshing = refresh is LoadState.Loading && items.itemCount > 0,
                onRefresh = { items.refresh() },
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    items.itemCount == 0 && refresh is LoadState.Loading -> FullScreenLoading()
                    items.itemCount == 0 && refresh is LoadState.Error -> ErrorState(refresh.error.messageRes(), onRetry = { items.retry() })
                    items.itemCount == 0 && refresh is LoadState.NotLoading && items.loadState.append.endOfPaginationReached ->
                        MessageState(Icons.Outlined.Inventory2, stringResource(R.string.no_results_title), stringResource(R.string.no_results_body))
                    else -> LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count = items.itemCount, key = items.itemKey { it.id }) { index ->
                            items[index]?.let { listing ->
                                ListingCard(
                                    listing = listing,
                                    onClick = { onOpenListing(listing.id) },
                                    onToggleFavorite = { viewModel.toggleFavorite(listing) },
                                )
                            }
                        }
                        when (val append = items.loadState.append) {
                            is LoadState.Loading -> item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            }
                            is LoadState.Error -> item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    TextButton(onClick = { items.retry() }) { Text(stringResource(append.error.messageRes()) + " · " + stringResource(R.string.retry)) }
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        FilterSheet(
            initial = query,
            onApply = { viewModel.applyFilters(it); showFilters = false },
            onDismiss = { showFilters = false },
        )
    }
}
