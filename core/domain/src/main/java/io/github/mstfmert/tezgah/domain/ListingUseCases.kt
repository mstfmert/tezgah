package io.github.mstfmert.tezgah.domain

import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.data.repository.RecentlyViewed
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import javax.inject.Inject

/** Loads one listing. A listing that is gone for good also leaves "Recently viewed". */
class GetListingUseCase @Inject constructor(
    private val listings: ListingRepository,
    private val recentlyViewed: RecentlyViewed,
) {
    suspend operator fun invoke(id: String): ListingDto = try {
        listings.listing(id)
    } catch (e: ApiError) {
        if (e.status == HTTP_NOT_FOUND) recentlyViewed.remove(id)
        throw e
    }

    private companion object {
        const val HTTP_NOT_FOUND = 404
    }
}

/**
 * Other listings like this one, for the shelf under its description. A quiet subcategory borrows from
 * its department so the shelf isn't one lonely card. Never fails: a shelf is an extra, so on an error
 * it is simply empty.
 */
class GetSimilarListingsUseCase @Inject constructor(
    private val listings: ListingRepository,
    private val catalogs: CatalogRepository,
) {
    suspend operator fun invoke(listing: ListingDto, limit: Int = DEFAULT_LIMIT): List<ListingDto> {
        suspend fun around(categoryId: String) = runCatching { listings.preview(ListingQuery(categoryId = categoryId), limit + 1) }
            .getOrDefault(emptyList())
            .filter { it.id != listing.id }

        var similar = around(listing.categoryId)
        val parent = catalogs.catalog.value.category(listing.categoryId)?.parentId
        if (similar.size < MIN_SIMILAR && parent != null) similar = (similar + around(parent)).distinctBy { it.id }
        return similar.take(limit)
    }

    companion object {
        const val DEFAULT_LIMIT = 10

        /** Below this the shelf borrows from the parent category. */
        const val MIN_SIMILAR = 3
    }
}
