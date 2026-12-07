package io.github.mstfmert.tezgah.ui.home

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.repository.RecentlyViewed
import io.github.mstfmert.tezgah.domain.GetHomeRailsUseCase
import io.github.mstfmert.tezgah.domain.Rail
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.shared.listingQueryOf
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** How many filters beyond the search text and top-level category are on, for the badge. */
fun ListingQuery.activeFilterCount(catalog: CatalogDto): Int {
    var count = 0
    if (categoryId != null && catalog.category(categoryId!!)?.parentId != null) count++
    if (city.isNotBlank()) count++
    if (district.isNotBlank()) count++
    if (minPriceKurus != null || maxPriceKurus != null) count++
    if (sort != SortOrder.NEWEST) count++
    count += attributes.count { it.value.isNotBlank() }
    return count
}

/** True when nothing narrows the feed except the city: the home page shows its discovery sections then. */
val ListingQuery.isBrowsing: Boolean get() = copy(city = "").isDefault

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val listings: ListingRepository,
    private val getRails: GetHomeRailsUseCase,
    catalogs: CatalogRepository,
    private val recentlyViewed: RecentlyViewed,
) : ViewModel() {
    val catalog: StateFlow<CatalogDto> = catalogs.catalog

    // The search and filters survive the process being killed in the background.
    private val _query = MutableStateFlow(restoreQuery(savedState[KEY_QUERY]))
    val query: StateFlow<ListingQuery> = _query.asStateFlow()

    // A saved search to run once the list arrives: opened from the home-screen widget. Taken out of the
    // saved state at once, so coming back to home later doesn't run it again.
    private var pendingSavedSearch: String? = savedState.remove<String>(ARG_SAVED_SEARCH)

    private val _rails = MutableStateFlow<List<Rail>>(emptyList())
    val rails: StateFlow<List<Rail>> = _rails.asStateFlow()

    // One-off messages for a snackbar: errors (a favorite that failed to save) and confirmations.
    private val _errors = MutableSharedFlow<Int>(extraBufferCapacity = 1)
    val errors: SharedFlow<Int> = _errors

    /** Listings opened on this device, newest first. */
    val recent: StateFlow<List<ListingDto>> = recentlyViewed.items
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _savedSearches = MutableStateFlow<List<SavedSearchDto>>(emptyList())
    val savedSearches: StateFlow<List<SavedSearchDto>> = _savedSearches.asStateFlow()
    private var signedIn = false

    // Typing waits for a pause before searching; Paging cancels the previous query's loads.
    @OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
    val feed: Flow<PagingData<ListingDto>> = _query
        .debounce(300)
        .distinctUntilChanged()
        .flatMapLatest { listings.feed(it) }
        .cachedIn(viewModelScope)

    private val _needsRefresh = MutableStateFlow(false)

    /** True when the feed should reload because a listing was published or its photos arrived. */
    val needsRefresh: StateFlow<Boolean> = _needsRefresh.asStateFlow()

    init {
        loadRails()
        viewModelScope.launch { _query.collect { savedState[KEY_QUERY] = it.toSavedState() } }
        viewModelScope.launch {
            listings.feedChanges.collect {
                _needsRefresh.value = true
                loadRails()
            }
        }
    }

    fun refreshHandled() {
        _needsRefresh.value = false
    }

    /** Reloads the shelves for the current city. A shelf with too few listings to look intentional is left out. */
    fun loadRails() {
        val city = _query.value.city
        viewModelScope.launch { _rails.value = getRails(city) }
    }

    fun setText(text: String) = _query.update { it.copy(text = text.take(100)) }

    /** Picking a top-level category from the chips clears filters that belonged to the old one. */
    fun setTopCategory(id: String?) = _query.update {
        if (id == it.categoryId) it else it.copy(categoryId = id, attributes = emptyMap())
    }

    /** Narrows everything on the page, shelves included, to one city ("" for all of Turkey). */
    fun setCity(city: String) {
        if (city == _query.value.city) return
        _query.update { it.copy(city = city, district = "") }
        loadRails()
    }

    fun applyFilters(query: ListingQuery) = _query.update { query.copy(text = it.text) }

    /** Opens a shelf's full results in the feed. */
    fun showRail(rail: Rail) = _query.update { rail.query.copy(text = "") }

    fun clearFilters() = _query.update { ListingQuery(text = it.text, city = it.city) }

    /** Leaves a search for the home page, keeping only the chosen city. */
    fun browse() = _query.update { ListingQuery(city = it.city) }

    /** Removes one filter, from the chips under the search bar. */
    fun removeFilter(filter: ActiveFilter) = _query.update { q ->
        when (filter) {
            is ActiveFilter.Category -> q.copy(categoryId = null, attributes = emptyMap())
            is ActiveFilter.Subcategory -> q.copy(categoryId = filter.parentId, attributes = emptyMap())
            ActiveFilter.City -> q.copy(city = "", district = "")
            ActiveFilter.Price -> q.copy(minPriceKurus = null, maxPriceKurus = null)
            ActiveFilter.Sort -> q.copy(sort = SortOrder.NEWEST)
            is ActiveFilter.Attribute -> q.copy(attributes = q.attributes - filter.key)
        }
    }

    /** Saved searches belong to an account: they load on sign-in and disappear on sign-out. */
    fun setSignedIn(value: Boolean) {
        signedIn = value
        if (value) refreshSavedSearches() else _savedSearches.value = emptyList()
    }

    /** Fresh "new since" counts, e.g. when the home page comes back into view. */
    fun refreshSavedSearches() {
        if (!signedIn) return
        viewModelScope.launch {
            runCatching { listings.savedSearches() }.onSuccess { searches ->
                _savedSearches.value = searches
                pendingSavedSearch?.let { id ->
                    pendingSavedSearch = null
                    searches.firstOrNull { it.id == id }?.let(::openSavedSearch)
                }
            }
        }
    }

    /** The saved search matching what is on screen now, if any. */
    fun savedMatch(query: ListingQuery, saved: List<SavedSearchDto>): SavedSearchDto? =
        saved.firstOrNull { listingQueryOf(it.parameters).cacheKey == query.copy(text = query.text.trim()).cacheKey }

    fun saveSearch() {
        val query = _query.value
        if (!signedIn || query.isBrowsing) return
        viewModelScope.launch {
            try {
                val saved = listings.saveSearch(query.toParameters())
                _savedSearches.update { list -> listOf(saved) + list.filterNot { it.id == saved.id } }
                _errors.tryEmit(R.string.search_saved)
            } catch (e: Exception) {
                _errors.tryEmit(e.messageRes())
            }
        }
    }

    /** Runs a saved search and resets its "new" count. */
    fun openSavedSearch(search: SavedSearchDto) {
        _query.value = listingQueryOf(search.parameters)
        _savedSearches.update { list -> list.map { if (it.id == search.id) it.copy(newCount = 0) else it } }
        viewModelScope.launch { runCatching { listings.markSavedSearchSeen(search.id) } }
    }

    fun deleteSavedSearch(search: SavedSearchDto) {
        _savedSearches.update { list -> list.filterNot { it.id == search.id } }
        viewModelScope.launch {
            try {
                listings.deleteSavedSearch(search.id)
                _errors.tryEmit(R.string.saved_search_removed)
            } catch (e: Exception) {
                refreshSavedSearches()
                _errors.tryEmit(e.messageRes())
            }
        }
    }

    fun clearRecent() {
        viewModelScope.launch { recentlyViewed.clear() }
    }

    fun toggleFavorite(listing: ListingDto) {
        val favorite = !listing.isFavorite
        // Shelves aren't backed by the feed cache, so they update here.
        _rails.update { rails -> rails.map { rail -> rail.copy(items = rail.items.map { if (it.id == listing.id) it.copy(isFavorite = favorite) else it }) } }
        viewModelScope.launch {
            try {
                listings.setFavorite(listing.id, favorite)
            } catch (e: Exception) {
                _rails.update { rails -> rails.map { rail -> rail.copy(items = rail.items.map { if (it.id == listing.id) it.copy(isFavorite = !favorite) else it }) } }
                _errors.tryEmit(e.messageRes())
            }
        }
    }
}

/** One removable chip under the search bar. */
sealed interface ActiveFilter {
    data class Category(val id: String) : ActiveFilter
    data class Subcategory(val id: String, val parentId: String?) : ActiveFilter
    data object City : ActiveFilter
    data object Price : ActiveFilter
    data object Sort : ActiveFilter
    data class Attribute(val key: String) : ActiveFilter
}

fun ListingQuery.activeFilters(catalog: CatalogDto): List<ActiveFilter> = buildList {
    categoryId?.let { id ->
        val category = catalog.category(id)
        if (category?.parentId == null) add(ActiveFilter.Category(id)) else add(ActiveFilter.Subcategory(id, category.parentId))
    }
    if (city.isNotBlank()) add(ActiveFilter.City)
    if (minPriceKurus != null || maxPriceKurus != null) add(ActiveFilter.Price)
    if (sort != SortOrder.NEWEST) add(ActiveFilter.Sort)
    attributes.filterValues { it.isNotBlank() }.keys.forEach { add(ActiveFilter.Attribute(it)) }
}

private const val KEY_QUERY = "query"

/** The home destination's deep-link argument naming a saved search to open (see the app's DeepLinks). */
const val ARG_SAVED_SEARCH = "savedSearch"

/** The query in a form a saved-state Bundle can hold: the same parameters the feed URL uses. */
internal fun ListingQuery.toSavedState(): HashMap<String, String> = HashMap(toParameters())

internal fun restoreQuery(saved: Map<String, String>?): ListingQuery = saved?.let(::listingQueryOf) ?: ListingQuery()
