package io.github.mstfmert.tezgah.widget

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CategoryDto
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import org.junit.Test

class WidgetRowsTest {
    private val catalog = CatalogDto(
        version = "test",
        categories = listOf(CategoryDto(id = "home.lighting", parentId = "home", nameTr = "Aydınlatma", nameEn = "Lighting")),
        attributes = emptyList(),
    )

    private fun search(id: String, newCount: Int, vararg parameters: Pair<String, String>) =
        SavedSearchDto(id, mapOf(*parameters), createdAt = 0, newCount = newCount)

    @Test
    fun `searches are named by their words, else their category, else all listings`() {
        val rows = widgetRows(
            listOf(
                search("a", 0, "q" to " lamba ", "category" to "home.lighting", "city" to "İzmir"),
                search("b", 0, "category" to "home.lighting", "district" to "Kadıköy", "city" to "İstanbul"),
                search("c", 0),
            ),
            catalog,
            turkish = true,
            allListings = "Tüm ilanlar",
        )

        assertThat(rows.map { it.title to it.subtitle }).containsExactly(
            "“lamba”" to "Aydınlatma · İzmir",
            "Aydınlatma" to "Kadıköy, İstanbul",
            "Tüm ilanlar" to "",
        ).inOrder()
    }

    @Test
    fun `searches with news come first, most news first, otherwise in the server's order`() {
        val rows = widgetRows(
            listOf(search("quiet-1", 0), search("some", 2), search("quiet-2", 0), search("most", 7)),
            catalog,
            turkish = false,
            allListings = "All listings",
        )

        assertThat(rows.map { it.id }).containsExactly("most", "some", "quiet-1", "quiet-2").inOrder()
        assertThat(rows.first().newCount).isEqualTo(7)
    }
}
