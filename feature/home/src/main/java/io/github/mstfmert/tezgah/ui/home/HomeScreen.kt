package io.github.mstfmert.tezgah.ui.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.domain.RailKind
import io.github.mstfmert.tezgah.shared.AttributeFilter
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CategoryDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.ListingCard
import io.github.mstfmert.tezgah.ui.components.ListingShelf
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.SectionTitle
import io.github.mstfmert.tezgah.ui.components.SkeletonCard
import io.github.mstfmert.tezgah.ui.components.cardAspect
import io.github.mstfmert.tezgah.ui.components.display
import io.github.mstfmert.tezgah.ui.components.iconVector
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.messageRes
import io.github.mstfmert.tezgah.ui.theme.Spacing

private val FullLine = StaggeredGridItemSpan.FullLine

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onOpenListing: (String) -> Unit,
    signedIn: Boolean,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    /** Hides the heart on your own listings: you can't save what you sell. */
    currentUserId: String? = null,
    onSell: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val rails by viewModel.rails.collectAsStateWithLifecycle()
    val items = viewModel.feed.collectAsLazyPagingItems()
    val needsRefresh by viewModel.needsRefresh.collectAsStateWithLifecycle()
    val recent by viewModel.recent.collectAsStateWithLifecycle()
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val focus = LocalFocusManager.current
    val grid = rememberLazyStaggeredGridState()
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showCities by rememberSaveable { mutableStateOf(false) }
    // Saving a search is when alerts start to matter, so that is when Android 13+ asks about notifications.
    val context = LocalContext.current
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val askForNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    LaunchedEffect(needsRefresh) {
        if (needsRefresh) {
            items.refresh()
            viewModel.refreshHandled()
        }
    }
    LaunchedEffect(Unit) { viewModel.errors.collect { snackbar.showSnackbar(resources.getString(it)) } }
    LaunchedEffect(signedIn) { viewModel.setSignedIn(signedIn) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshSavedSearches() }
    // A new search starts at the top.
    LaunchedEffect(query.cacheKey) { if (items.itemCount > 0) grid.scrollToItem(0) }

    val refresh = items.loadState.refresh
    val topLevel = remember(catalog) { catalog.topLevel().filter { it.isActive } }
    val filterCount = query.activeFilterCount(catalog)
    val browsing = query.isBrowsing
    val toggleFavorite: (ListingDto) -> (() -> Unit)? = { listing ->
        if (listing.seller.id == currentUserId) {
            null
        } else {
            { if (signedIn) viewModel.toggleFavorite(listing) else onSignIn() }
        }
    }

    // Back from a search returns to the home page rather than leaving the app.
    BackHandler(enabled = !browsing) {
        focus.clearFocus()
        viewModel.browse()
    }

    Box(modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = refresh is LoadState.Loading && items.itemCount > 0,
            onRefresh = {
                items.refresh()
                viewModel.loadRails()
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(minSize = 160.dp),
                state = grid,
                contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalItemSpacing = Spacing.sm,
                modifier = Modifier.fillMaxSize().statusBarsPadding().testTag("feed"),
            ) {
                item(span = FullLine, contentType = "header") {
                    Column(Modifier.padding(top = Spacing.md)) {
                        TopBar(city = query.city, onCity = { showCities = true })
                        Spacer(Modifier.height(Spacing.md))
                        SearchBar(
                            text = query.text,
                            onTextChange = viewModel::setText,
                            onSearch = { focus.clearFocus() },
                            filterCount = filterCount,
                            onFilters = { showFilters = true },
                        )
                    }
                }

                if (browsing) {
                    item(span = FullLine, contentType = "categories") {
                        CategoryTiles(topLevel, onPick = { viewModel.setTopCategory(it.id) })
                    }
                    if (savedSearches.isNotEmpty()) {
                        item(span = FullLine, key = "saved-searches", contentType = "saved") {
                            SavedSearchesSection(
                                searches = savedSearches,
                                catalog = catalog,
                                onOpen = viewModel::openSavedSearch,
                                onDelete = viewModel::deleteSavedSearch,
                                modifier = Modifier.padding(top = Spacing.lg),
                            )
                        }
                    }
                    if (recent.isNotEmpty()) {
                        item(span = FullLine, key = "recent", contentType = "rail") {
                            ListingShelf(
                                title = stringResource(R.string.recently_viewed),
                                items = recent,
                                onOpen = onOpenListing,
                                toggleFavorite = { null },
                                modifier = Modifier.padding(top = Spacing.lg),
                                action = { TextButton(onClick = viewModel::clearRecent) { Text(stringResource(R.string.clear)) } },
                            )
                        }
                    }
                    item(span = FullLine, contentType = "banner") { SellBanner(onSell) }
                    rails.forEach { rail ->
                        item(span = FullLine, key = "rail-${rail.kind}", contentType = "rail") {
                            ListingShelf(
                                title = stringResource(rail.kind.title),
                                items = rail.items,
                                onOpen = onOpenListing,
                                toggleFavorite = toggleFavorite,
                                onSeeAll = { viewModel.showRail(rail) },
                                modifier = Modifier.padding(top = Spacing.lg),
                            )
                        }
                    }
                    item(span = FullLine, contentType = "title") {
                        SectionTitle(stringResource(R.string.latest_listings), Modifier.padding(top = Spacing.lg, bottom = Spacing.xs))
                    }
                } else {
                    item(span = FullLine, contentType = "refine") {
                        RefineRow(
                            catalog = catalog,
                            query = query,
                            topLevel = topLevel,
                            onCategory = viewModel::setTopCategory,
                            onRemove = viewModel::removeFilter,
                            onClear = viewModel::clearFilters,
                        )
                    }
                    if (signedIn) {
                        item(span = FullLine, contentType = "save") {
                            SaveSearchButton(
                                saved = viewModel.savedMatch(query, savedSearches),
                                onSave = {
                                    viewModel.saveSearch()
                                    askForNotifications()
                                },
                                onUnsave = viewModel::deleteSavedSearch,
                            )
                        }
                    }
                }

                when {
                    items.itemCount == 0 && refresh is LoadState.Loading -> {
                        items(6, contentType = { "skeleton" }) { index -> SkeletonCard(aspect = if (index % 3 == 0) 0.78f else 1f) }
                    }

                    items.itemCount == 0 && refresh is LoadState.Error -> {
                        item(span = FullLine) {
                            ErrorState(refresh.error.messageRes(), onRetry = items::retry, modifier = Modifier.height(360.dp))
                        }
                    }

                    items.itemCount == 0 && refresh is LoadState.NotLoading -> {
                        item(span = FullLine) {
                            MessageState(
                                Icons.Outlined.SearchOff,
                                stringResource(R.string.no_results_title),
                                body = stringResource(R.string.no_results_body),
                                modifier = Modifier.height(360.dp),
                            ) {
                                if (filterCount > 0) OutlinedButton(onClick = viewModel::clearFilters) { Text(stringResource(R.string.clear_filters)) }
                            }
                        }
                    }

                    else -> {
                        items(items.itemCount, key = items.itemKey { it.id }, contentType = { "listing" }) { index ->
                            val listing = items[index] ?: return@items
                            ListingCard(
                                listing = listing,
                                onClick = { onOpenListing(listing.id) },
                                onToggleFavorite = toggleFavorite(listing),
                                aspect = listing.cardAspect(),
                                // A listing can be on a shelf too; only the grid card flies into the listing page.
                                shared = true,
                            )
                        }
                        if (items.loadState.append is LoadState.Loading) {
                            item(span = FullLine) {
                                Box(Modifier.fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                        if (items.loadState.append is LoadState.Error) {
                            item(span = FullLine) {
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
    if (showCities) {
        CitySheet(
            current = query.city,
            onPick = {
                viewModel.setCity(it)
                showCities = false
            },
            onDismiss = { showCities = false },
        )
    }
}

// ---------- Header ----------

@Composable
private fun TopBar(city: String, onCity: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(start = Spacing.xs)) {
        Wordmark(Modifier.weight(1f))
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            shadowElevation = 1.dp,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClickLabel = stringResource(R.string.a11y_change_city), role = Role.Button, onClick = onCity)
                .testTag("city_pill"),
        ) {
            Row(Modifier.padding(start = Spacing.md, end = Spacing.sm, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    city.ifBlank { stringResource(R.string.all_turkey) },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                Icon(Icons.Outlined.ExpandMore, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** "tezgah." with the accent dot: the brand, set in type rather than a bitmap logo. */
@Composable
private fun Wordmark(modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.secondary
    Text(
        buildAnnotatedString {
            append("tezgah")
            withStyle(SpanStyle(color = accent)) { append(".") }
        },
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp),
        modifier = modifier,
    )
}

@Composable
private fun SearchBar(text: String, onTextChange: (String) -> Unit, onSearch: () -> Unit, filterCount: Int, onFilters: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 3.dp,
        modifier = Modifier.fillMaxWidth().height(58.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.weight(1f).testTag("search"),
            )
            Box(
                Modifier
                    .padding(end = 4.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(role = Role.Button, onClick = onFilters),
                contentAlignment = Alignment.Center,
            ) {
                BadgedBox(badge = {
                    if (filterCount > 0) Badge(containerColor = MaterialTheme.colorScheme.secondary, modifier = Modifier.offset(x = 4.dp, y = (-4).dp)) { Text("$filterCount") }
                }) {
                    Icon(Icons.Outlined.Tune, contentDescription = stringResource(R.string.filters), tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

// ---------- Discovery sections ----------

/** Departments as round tinted icons, two rows deep when the screen is wide enough to show them. */
@Composable
private fun CategoryTiles(categories: List<CategoryDto>, onPick: (CategoryDto) -> Unit) {
    Column(Modifier.padding(top = Spacing.lg)) {
        SectionTitle(stringResource(R.string.categories))
        Spacer(Modifier.height(Spacing.sm))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs), contentPadding = PaddingValues(end = Spacing.lg)) {
            items(categories, key = { it.id }) { category ->
                val (container, content) = categoryTint(category.icon)
                Column(
                    Modifier
                        .width(78.dp)
                        .clip(MaterialTheme.shapes.small)
                        .clickable(role = Role.Button) { onPick(category) }
                        .padding(vertical = Spacing.xs)
                        .testTag("category_${category.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(60.dp).clip(RoundedCornerShape(20.dp)).background(container), contentAlignment = Alignment.Center) {
                        Icon(category.iconVector, contentDescription = null, tint = content, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        category.label(),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        minLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** Soft background and icon color for each department, so the row reads at a glance. */
@Composable
private fun categoryTint(icon: String): Pair<Color, Color> {
    val accent = when (icon) {
        "devices" -> Color(0xFF2F5BD3)
        "chair" -> Color(0xFFB5541C)
        "kitchen" -> Color(0xFF1F7A5C)
        "apparel" -> Color(0xFFB0336A)
        "child" -> Color(0xFFB07D00)
        "sports" -> Color(0xFF00796B)
        "book" -> Color(0xFF5E35B1)
        "handyman" -> Color(0xFFC25E00)
        "pets" -> Color(0xFF7A4E21)
        "spa" -> Color(0xFFC2185B)
        "car_repair" -> Color(0xFF1565C0)
        "work" -> Color(0xFF455A64)
        else -> Color(0xFF5E5F66)
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (dark) accent.copy(alpha = 0.22f) to accent.lighten() else accent.copy(alpha = 0.11f) to accent
}

private fun Color.lighten(): Color = Color(red + (1 - red) * 0.45f, green + (1 - green) * 0.45f, blue + (1 - blue) * 0.45f, alpha)

/** The invitation to sell: dark card, one line of copy, one button. */
@Composable
private fun SellBanner(onSell: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.inverseSurface,
        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg),
    ) {
        Box {
            Box(
                Modifier.align(Alignment.CenterEnd).offset(x = 36.dp).size(150.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)),
            )
            Icon(
                Icons.Outlined.Sell,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = Spacing.xl).size(48.dp),
            )
            Column(Modifier.padding(Spacing.xl).fillMaxWidth(0.72f)) {
                Text(
                    stringResource(R.string.banner_overline),
                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.secondary,
                )
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.banner_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(Spacing.md))
                Surface(
                    color = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary,
                    shape = CircleShape,
                    modifier = Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onSell).testTag("banner_sell"),
                ) {
                    Text(
                        stringResource(R.string.banner_action),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

// ---------- Search mode ----------

/** While searching: departments (or the chosen one's subcategories) and the filters that are on, each removable. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RefineRow(
    catalog: CatalogDto,
    query: ListingQuery,
    topLevel: List<CategoryDto>,
    onCategory: (String?) -> Unit,
    onRemove: (ActiveFilter) -> Unit,
    onClear: () -> Unit,
) {
    val selected = query.categoryId?.let { catalog.category(it) }
    val top = selected?.let { s -> topLevel.firstOrNull { s.id in catalog.subtreeIds(it.id) } }
    Column(Modifier.padding(top = Spacing.md, bottom = Spacing.xs)) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            if (top == null) {
                items(topLevel, key = { it.id }) { category ->
                    CategoryChip(category.label(), category.iconVector, selected = false) { onCategory(category.id) }
                }
            } else {
                // Tapping the chosen department again leaves it, back to every department.
                item(key = "top") { CategoryChip(top.label(), top.iconVector, selected = selected.id == top.id) { onCategory(if (selected.id == top.id) null else top.id) } }
                items(catalog.children(top.id), key = { it.id }) { sub ->
                    CategoryChip(sub.label(), null, selected = selected.id == sub.id) { onCategory(if (selected.id == sub.id) top.id else sub.id) }
                }
            }
        }
        // Categories already show as selected chips above.
        val filters = query.activeFilters(catalog).filterNot { it is ActiveFilter.Category || it is ActiveFilter.Subcategory }
        if (filters.isNotEmpty()) {
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                filters.forEach { filter ->
                    InputChip(
                        selected = true,
                        onClick = { onRemove(filter) },
                        label = { Text(filter.text(catalog, query), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.remove_filter), modifier = Modifier.size(16.dp)) },
                        shape = CircleShape,
                        colors = InputChipDefaults.inputChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTrailingIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        ),
                        border = null,
                    )
                }
                if (filters.size > 1) {
                    TextButton(onClick = onClear) { Text(stringResource(R.string.clear_filters)) }
                }
            }
        }
    }
}

@Composable
internal fun ActiveFilter.text(catalog: CatalogDto, query: ListingQuery): String = when (this) {
    is ActiveFilter.Category -> catalog.category(id)?.label().orEmpty()

    is ActiveFilter.Subcategory -> catalog.category(id)?.label().orEmpty()

    ActiveFilter.City -> listOf(query.district, query.city).filter { it.isNotBlank() }.joinToString(", ")

    ActiveFilter.Price -> listOfNotNull(query.minPriceKurus?.let { Money.format(it) }, query.maxPriceKurus?.let { Money.format(it) })
        .joinToString(" – ").let { text ->
            when {
                query.minPriceKurus == null -> "≤ $text"
                query.maxPriceKurus == null -> "≥ $text"
                else -> text
            }
        }

    ActiveFilter.Sort -> stringResource(query.sort.label)

    is ActiveFilter.Attribute -> {
        val attribute = catalog.attribute(key)
        val raw = query.attributes[key].orEmpty()
        if (attribute == null) {
            raw
        } else {
            val value = when (val filter = AttributeFilter.parse(attribute, raw)) {
                is AttributeFilter.AnyOf -> filter.values.take(2).map { attribute.display(it) }.joinToString(", ") +
                    if (filter.values.size > 2) " +${filter.values.size - 2}" else ""

                is AttributeFilter.Range -> listOfNotNull(filter.min, filter.max).joinToString("–") + (attribute.unit?.let { " $it" } ?: "")

                null -> raw
            }
            "${attribute.label()}: $value"
        }
    }
}

@Composable
private fun CategoryChip(label: String, icon: ImageVector?, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        leadingIcon = icon?.let { { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) } },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = if (selected) null else FilterChipDefaults.filterChipBorder(enabled = true, selected = false, borderColor = MaterialTheme.colorScheme.outlineVariant),
    )
}

// ---------- City ----------

private val popularCities = listOf(
    "İstanbul", "Ankara", "İzmir", "Bursa", "Antalya", "Konya", "Adana", "Kocaeli", "Gaziantep", "Mersin",
    "Kayseri", "Eskişehir", "Samsun", "Denizli", "Muğla", "Trabzon", "Tekirdağ", "Sakarya", "Diyarbakır", "Malatya",
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CitySheet(current: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var typed by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = Spacing.screen).navigationBarsPadding()) {
            Text(stringResource(R.string.choose_city), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(Spacing.md))
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it.take(40) },
                placeholder = { Text(stringResource(R.string.city)) },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (typed.isNotBlank()) onPick(typed.trim()) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(Spacing.md))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                CategoryChip(stringResource(R.string.all_turkey), Icons.Outlined.LocationOn, selected = current.isBlank()) { onPick("") }
                popularCities.filter { typed.isBlank() || it.contains(typed.trim(), ignoreCase = true) }.forEach { city ->
                    CategoryChip(city, null, selected = city == current) { onPick(city) }
                }
            }
            Spacer(Modifier.height(Spacing.xl))
        }
    }
}

/** The heading above each home shelf. */
@get:StringRes
private val RailKind.title: Int
    get() = when (this) {
        RailKind.PHONES -> R.string.rail_phones
        RailKind.BUDGET -> R.string.rail_budget
        RailKind.HOME -> R.string.rail_home
        RailKind.TECH -> R.string.rail_tech
        RailKind.FASHION -> R.string.rail_fashion
    }
