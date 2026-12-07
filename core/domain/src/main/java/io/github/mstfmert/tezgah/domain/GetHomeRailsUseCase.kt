package io.github.mstfmert.tezgah.domain

import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject

/** The home page's horizontal shelves, in display order. The UI gives each one its title. */
enum class RailKind(val query: ListingQuery) {
    PHONES(ListingQuery(categoryId = "electronics.phones")),
    BUDGET(ListingQuery(maxPriceKurus = 200_000)),
    HOME(ListingQuery(categoryId = "home")),
    TECH(ListingQuery(categoryId = "electronics")),
    FASHION(ListingQuery(categoryId = "fashion")),
}

/** One shelf: its kind, the query behind "See all", and the first few listings. */
data class Rail(val kind: RailKind, val query: ListingQuery, val items: List<ListingDto>)

/**
 * Loads every shelf for a city ("" for all of Turkey) in parallel. A shelf that fails, or has too
 * few listings to look intentional, is left out rather than failing the page.
 */
class GetHomeRailsUseCase @Inject constructor(private val listings: ListingRepository) {
    suspend operator fun invoke(city: String): List<Rail> = coroutineScope {
        RailKind.entries.map { kind ->
            async {
                val query = kind.query.copy(city = city)
                runCatching { listings.preview(query, RAIL_SIZE) }.getOrNull()
                    ?.takeIf { it.size >= MIN_RAIL_ITEMS }
                    ?.let { Rail(kind, query, it) }
            }
        }.awaitAll().filterNotNull()
    }

    companion object {
        const val RAIL_SIZE = 10
        const val MIN_RAIL_ITEMS = 3
    }
}
