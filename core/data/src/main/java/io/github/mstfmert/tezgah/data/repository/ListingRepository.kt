package io.github.mstfmert.tezgah.data.repository

import androidx.paging.ExperimentalPagingApi
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import io.github.mstfmert.tezgah.data.local.TezgahDatabase
import io.github.mstfmert.tezgah.data.local.toDto
import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.data.work.PhotoUploadScheduler
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.PriceHintDto
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.runningFold
import java.io.File

class ListingRepository(
    private val api: TezgahApi,
    private val db: TezgahDatabase,
    private val uploads: PhotoUploadScheduler,
) {
    private val dao = db.feedDao()
    private val localChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Emits when the cached feed no longer matches the server: the user published or changed a
     * listing, or the photos of one finished uploading.
     */
    val feedChanges: Flow<Unit> = merge(
        localChanges,
        uploads.pendingListingIds()
            .runningFold(emptySet<String>() to emptySet<String>()) { (_, previous), current -> previous to current }
            .filter { (previous, current) -> (previous - current).isNotEmpty() }
            .map { },
    )

    /** Listings whose photos are still uploading, to show a progress badge. */
    val uploading: Flow<Set<String>> = uploads.pendingListingIds()

    @OptIn(ExperimentalPagingApi::class)
    fun feed(query: ListingQuery): Flow<PagingData<ListingDto>> = Pager(
        config = PagingConfig(pageSize = PAGE_SIZE, prefetchDistance = PAGE_SIZE / 2, enablePlaceholders = false),
        remoteMediator = FeedRemoteMediator(query, api, db),
        pagingSourceFactory = { dao.pagingSource(query.cacheKey) },
    ).flow.map { data -> data.map { it.toDto() } }

    /** The first few results of a query, for the home page rails. Not cached: rails refresh with the page. */
    suspend fun preview(query: ListingQuery, limit: Int = 10): List<ListingDto> = api.listings(query, null, limit).items

    suspend fun savedSearches(): List<SavedSearchDto> = api.savedSearches()
    suspend fun saveSearch(parameters: Map<String, String>): SavedSearchDto = api.saveSearch(parameters)
    suspend fun markSavedSearchSeen(id: String) = api.markSavedSearchSeen(id)
    suspend fun deleteSavedSearch(id: String) = api.deleteSavedSearch(id)

    suspend fun listing(id: String): ListingDto = api.listing(id)

    suspend fun sellerListings(sellerId: String): List<ListingDto> = api.userListings(sellerId)

    suspend fun priceHint(categoryId: String): PriceHintDto? = runCatching { api.priceHint(categoryId) }.getOrNull()

    /**
     * Flips the favorite flag in the local cache first so the heart responds instantly,
     * then tells the server and rolls back if that fails.
     */
    suspend fun setFavorite(listingId: String, favorite: Boolean) {
        dao.setFavorite(listingId, favorite)
        try {
            api.setFavorite(listingId, favorite)
        } catch (e: Exception) {
            dao.setFavorite(listingId, !favorite)
            throw e
        }
    }

    suspend fun favorites(): List<ListingDto> = api.favorites()

    suspend fun myListings(): List<ListingDto> = api.myListings()

    /**
     * Creates the listing, then hands its prepared photos to a background upload. [draftId] is sent
     * as the idempotency key, so tapping "publish" again after a timeout can't post it twice.
     */
    suspend fun create(request: CreateListingRequest, photos: List<File>, draftId: String): ListingDto {
        val listing = api.createListing(request, draftId)
        if (photos.isNotEmpty()) uploads.schedule(listing.id, photos)
        localChanges.tryEmit(Unit)
        return listing
    }

    suspend fun update(id: String, request: UpdateListingRequest): ListingDto {
        val updated = api.updateListing(id, request)
        localChanges.tryEmit(Unit)
        return updated
    }

    suspend fun markSold(id: String): ListingDto {
        val updated = api.updateListing(id, UpdateListingRequest(status = ListingStatus.SOLD))
        dao.deleteListing(id)
        return updated
    }

    suspend fun delete(id: String) {
        api.deleteListing(id)
        dao.deleteListing(id)
    }

    suspend fun clearCache() {
        dao.clearEverything()
        dao.clearAllKeys()
    }

    companion object {
        const val PAGE_SIZE = 20
    }
}
