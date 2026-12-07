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
import io.github.mstfmert.tezgah.shared.ListingStatus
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
     * Emits when the cached feed no longer matches the server: the user published a listing,
     * or the photos of one finished uploading.
     */
    val feedChanges: Flow<Unit> = merge(
        localChanges,
        uploads.pendingListingIds()
            .runningFold(emptySet<Long>() to emptySet<Long>()) { (_, previous), current -> previous to current }
            .filter { (previous, current) -> (previous - current).isNotEmpty() }
            .map { },
    )

    @OptIn(ExperimentalPagingApi::class)
    fun feed(query: ListingQuery): Flow<PagingData<ListingDto>> = Pager(
        config = PagingConfig(pageSize = PAGE_SIZE, prefetchDistance = PAGE_SIZE / 2, enablePlaceholders = false),
        remoteMediator = FeedRemoteMediator(query, api, db),
        pagingSourceFactory = { dao.pagingSource(query.cacheKey) },
    ).flow.map { data -> data.map { it.toDto() } }

    suspend fun listing(id: Long): ListingDto = api.listing(id)

    /**
     * Flips the favorite flag in the local cache first so the heart responds instantly,
     * then tells the server and rolls back if that fails.
     */
    suspend fun setFavorite(listingId: Long, favorite: Boolean) {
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

    /** Creates the listing, then hands its prepared photos to a background upload. */
    suspend fun create(request: CreateListingRequest, photos: List<File>): ListingDto {
        val listing = api.createListing(request)
        if (photos.isNotEmpty()) uploads.schedule(listing.id, photos)
        localChanges.tryEmit(Unit)
        return listing
    }

    suspend fun markSold(id: Long): ListingDto {
        val updated = api.updateListing(id, UpdateListingRequest(status = ListingStatus.SOLD))
        dao.deleteListing(id)
        return updated
    }

    suspend fun delete(id: Long) {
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
