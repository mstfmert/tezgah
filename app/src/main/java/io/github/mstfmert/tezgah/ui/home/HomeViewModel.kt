package io.github.mstfmert.tezgah.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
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

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val listings: ListingRepository,
    catalogs: CatalogRepository,
) : ViewModel() {
    val catalog: StateFlow<CatalogDto> = catalogs.catalog

    private val _query = MutableStateFlow(ListingQuery())
    val query: StateFlow<ListingQuery> = _query.asStateFlow()

    private val _errors = MutableSharedFlow<Int>(extraBufferCapacity = 1)

    /** One-off error messages (e.g. a favorite that failed to save) for a snackbar. */
    val errors: SharedFlow<Int> = _errors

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
        viewModelScope.launch { listings.feedChanges.collect { _needsRefresh.value = true } }
    }

    fun refreshHandled() {
        _needsRefresh.value = false
    }

    fun setText(text: String) = _query.update { it.copy(text = text.take(100)) }

    /** Picking a top-level category from the chips clears filters that belonged to the old one. */
    fun setTopCategory(id: String?) = _query.update {
        if (id == it.categoryId) it else it.copy(categoryId = id, attributes = emptyMap())
    }

    fun applyFilters(query: ListingQuery) = _query.update { query.copy(text = it.text) }

    fun clearFilters() = _query.update { ListingQuery(text = it.text) }

    fun toggleFavorite(listing: ListingDto) {
        viewModelScope.launch {
            try {
                listings.setFavorite(listing.id, !listing.isFavorite)
            } catch (e: Exception) {
                _errors.tryEmit(e.messageRes())
            }
        }
    }
}
