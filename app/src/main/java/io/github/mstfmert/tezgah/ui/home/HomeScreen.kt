package io.github.mstfmert.tezgah.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.ListingCard
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.iconVector
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.messageRes
import io.github.mstfmert.tezgah.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenListing: (String) -> Unit,
    signedIn: Boolean,
    /** Hides the heart on your own listings: you can't save what you sell. */
    currentUserId: String? = null,
    onSignIn: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val items = viewModel.feed.collectAsLazyPagingItems()
    val needsRefresh by viewModel.needsRefresh.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val grid = rememberLazyGridState()
    var showFilters by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(needsRefresh) {
        if (needsRefresh) {
            items.refresh()
            viewModel.refreshHandled()
        }
    }
    LaunchedEffect(Unit) { viewModel.errors.collect { snackbar.showSnackbar(context.getString(it)) } }
    // A new search starts at the top.
    LaunchedEffect(query.cacheKey) { if (items.itemCount > 0) grid.scrollToItem(0) }

    val refresh = items.loadState.refresh
    val topLevel = remember(catalog) { catalog.topLevel().filter { it.isActive } }
    val selectedTop = query.categoryId?.let { id -> topLevel.firstOrNull { id in catalog.subtreeIds(it.id) } }
    val filterCount = query.activeFilterCount(catalog)

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = refresh is LoadState.Loading && items.itemCount > 0,
            onRefresh = { items.refresh() },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 160.dp),
                state = grid,
                contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                modifier = Modifier.fillMaxSize().statusBarsPadding().testTag("feed"),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                    Column {
                        Text(
                            stringResource(R.string.home_title),
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.padding(top = Spacing.lg, start = Spacing.xs, bottom = Spacing.md),
                        )
                        SearchBar(
                            text = query.text,
                            onTextChange = viewModel::setText,
                            onSearch = { focus.clearFocus() },
                            filterCount = filterCount,
                            onFilters = { showFilters = true },
                        )
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "categories") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        contentPadding = PaddingValues(vertical = Spacing.md),
                    ) {
                        item {
                            CategoryChip(
                                label = stringResource(R.string.all_categories),
                                icon = Icons.Outlined.GridView,
                                selected = selectedTop == null,
                                onClick = { viewModel.setTopCategory(null) },
                            )
                        }
                        items(topLevel, key = { it.id }) { category ->
                            CategoryChip(
                                label = category.label(),
                                icon = category.iconVector,
                                selected = selectedTop?.id == category.id,
                                onClick = { viewModel.setTopCategory(if (selectedTop?.id == category.id) null else category.id) },
                            )
                        }
                    }
                }
                if (filterCount > 0) {
                    item(span = { GridItemSpan(maxLineSpan) }, contentType = "filters") {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = Spacing.sm)) {
                            Text(
                                stringResource(R.string.filters_active, filterCount),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f).padding(start = Spacing.xs),
                            )
                            OutlinedButton(onClick = viewModel::clearFilters, contentPadding = PaddingValues(horizontal = Spacing.md)) {
                                Text(stringResource(R.string.clear_filters))
                            }
                        }
                    }
                }

                when {
                    items.itemCount == 0 && refresh is LoadState.Loading -> {
                        items(6, contentType = { "skeleton" }) { SkeletonCard() }
                    }
                    items.itemCount == 0 && refresh is LoadState.Error -> {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            ErrorState(refresh.error.messageRes(), onRetry = items::retry, modifier = Modifier.height(360.dp))
                        }
                    }
                    items.itemCount == 0 && refresh is LoadState.NotLoading -> {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            MessageState(
                                Icons.Outlined.SearchOff,
                                stringResource(R.string.no_results_title),
                                body = stringResource(R.string.no_results_body),
                                modifier = Modifier.height(360.dp),
                            )
                        }
                    }
                    else -> {
                        items(items.itemCount, key = items.itemKey { it.id }, contentType = { "listing" }) { index ->
                            val listing = items[index] ?: return@items
                            ListingCard(
                                listing = listing,
                                onClick = { onOpenListing(listing.id) },
                                onToggleFavorite = if (listing.seller.id == currentUserId) null else {
                                    { if (signedIn) viewModel.toggleFavorite(listing) else onSignIn() }
                                },
                            )
                        }
                        if (items.loadState.append is LoadState.Loading) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                        if (items.loadState.append is LoadState.Error) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(Modifier.fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.Center) {
                                    OutlinedButton(onClick = items::retry) { Text(stringResource(R.string.retry)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    if (showFilters) {
        FilterSheet(
            catalog = catalog,
            initial = query,
            onDismiss = { showFilters = false },
            onApply = {
                viewModel.applyFilters(it)
                showFilters = false
            },
        )
    }
}

@Composable
private fun SearchBar(text: String, onTextChange: (String) -> Unit, onSearch: () -> Unit, filterCount: Int, onFilters: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextField(
            value = text,
            onValueChange = onTextChange,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = if (text.isNotEmpty()) {
                {
                    IconButton(onClick = { onTextChange("") }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.clear_search))
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = CircleShape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.weight(1f).testTag("search"),
        )
        Spacer(Modifier.width(Spacing.sm))
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            IconButton(onClick = onFilters) {
                BadgedBox(badge = {
                    if (filterCount > 0) Badge(containerColor = MaterialTheme.colorScheme.secondary) { Text("$filterCount") }
                }) {
                    Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.filters), tint = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }
    }
}

@Composable
private fun CategoryChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = if (selected) null else FilterChipDefaults.filterChipBorder(enabled = true, selected = false, borderColor = MaterialTheme.colorScheme.outlineVariant),
    )
}

@Composable
private fun SkeletonCard() {
    Column(Modifier.padding(bottom = Spacing.sm)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(4f / 5f).clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Spacer(Modifier.height(Spacing.sm))
        Box(Modifier.width(72.dp).height(14.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(0.8f).height(12.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer))
    }
}
