package io.github.mstfmert.tezgah.domain

import io.github.mstfmert.tezgah.data.repository.ListingRepository
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import javax.inject.Inject

/** Saved searches with listings the user hasn't been told about yet. */
data class SavedSearchAlert(val newListings: Int, val searches: List<SavedSearchDto>) {
    /** The search text to name in the notification, when exactly one search has news and it has text. */
    val singleSearchText: String? get() = searches.singleOrNull()?.parameters?.get("q")?.takeIf { it.isNotBlank() }
}

/**
 * The result of a check: what to show, the counts to remember so the same listings aren't announced
 * twice, and every saved search as fetched (for the home-screen widget).
 */
data class SavedSearchCheck(val alert: SavedSearchAlert?, val notified: Map<String, Int>, val searches: List<SavedSearchDto> = emptyList())

/**
 * Decides whether new listings in the user's saved searches are worth a notification. The server
 * counts listings since the user last opened each search; only the part of that count the user
 * hasn't already been told about counts. Opening a search resets its count, so later arrivals alert again.
 */
fun checkSavedSearches(searches: List<SavedSearchDto>, notified: Map<String, Int>): SavedSearchCheck {
    val fresh = searches.filter { it.newCount > (notified[it.id] ?: 0) }
    val alert = if (fresh.isEmpty()) null else SavedSearchAlert(fresh.sumOf { it.newCount - (notified[it.id] ?: 0) }, fresh)
    return SavedSearchCheck(alert, searches.filter { it.newCount > 0 }.associate { it.id to it.newCount }, searches)
}

class CheckSavedSearchesUseCase @Inject constructor(private val listings: ListingRepository) {
    suspend operator fun invoke(notified: Map<String, Int>): SavedSearchCheck = checkSavedSearches(listings.savedSearches(), notified)
}
