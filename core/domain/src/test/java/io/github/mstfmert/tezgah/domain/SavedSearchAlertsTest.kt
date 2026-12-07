package io.github.mstfmert.tezgah.domain

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import org.junit.Test

class SavedSearchAlertsTest {
    private fun search(id: String, newCount: Int, text: String? = null) =
        SavedSearchDto(id, buildMap { text?.let { put("q", it) } }, createdAt = 0, newCount = newCount)

    @Test
    fun `nothing new is no alert`() {
        val check = checkSavedSearches(listOf(search("a", 0), search("b", 0)), emptyMap())
        assertThat(check.alert).isNull()
        assertThat(check.notified).isEmpty()
    }

    @Test
    fun `one search with news is named in the alert`() {
        val check = checkSavedSearches(listOf(search("a", 3, "iphone"), search("b", 0, "bisiklet")), emptyMap())
        assertThat(check.alert!!.newListings).isEqualTo(3)
        assertThat(check.alert!!.singleSearchText).isEqualTo("iphone")
        assertThat(check.notified).containsExactly("a", 3)
    }

    @Test
    fun `listings already announced are not announced again`() {
        val first = checkSavedSearches(listOf(search("a", 3)), emptyMap())
        assertThat(checkSavedSearches(listOf(search("a", 3)), first.notified).alert).isNull()

        // Two more arrive: only those two are news.
        val second = checkSavedSearches(listOf(search("a", 5), search("b", 1, "lamba")), first.notified)
        assertThat(second.alert!!.newListings).isEqualTo(3)
        assertThat(second.alert!!.searches.map { it.id }).containsExactly("a", "b")
        assertThat(second.alert!!.singleSearchText).isNull()
    }

    @Test
    fun `opening a search resets it, so later arrivals alert again`() {
        val announced = mapOf("a" to 4)
        val opened = checkSavedSearches(listOf(search("a", 0)), announced)
        assertThat(opened.alert).isNull()
        assertThat(opened.notified).isEmpty()

        assertThat(checkSavedSearches(listOf(search("a", 1)), opened.notified).alert!!.newListings).isEqualTo(1)
    }
}
