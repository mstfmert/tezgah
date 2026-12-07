package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ListingQueryTest {
    @Test
    fun defaultQuerySendsOnlySort() {
        assertThat(ListingQuery().toParameters()).containsExactly("sort", "NEWEST")
        assertThat(ListingQuery().isDefault).isTrue()
    }

    @Test
    fun cacheKeyIgnoresCaseAndSurroundingSpaces() {
        val a = ListingQuery(text = " Bisiklet ", city = "ANKARA")
        val b = ListingQuery(text = "bisiklet", city = "ankara")
        assertThat(a.cacheKey).isEqualTo(b.cacheKey)
    }

    @Test
    fun differentFiltersGiveDifferentKeys() {
        val keys = setOf(
            ListingQuery().cacheKey,
            ListingQuery(category = Category.BOOKS).cacheKey,
            ListingQuery(sort = SortOrder.PRICE_ASC).cacheKey,
            ListingQuery(minPriceKurus = 100).cacheKey,
            ListingQuery(maxPriceKurus = 100).cacheKey,
        )
        assertThat(keys).hasSize(5)
    }

    @Test
    fun allFiltersBecomeParameters() {
        val params = ListingQuery(
            text = "telefon",
            category = Category.ELECTRONICS,
            city = "İzmir",
            minPriceKurus = 1000,
            maxPriceKurus = 5000,
            sort = SortOrder.PRICE_DESC,
        ).toParameters()
        assertThat(params).containsExactly(
            "q", "telefon",
            "category", "ELECTRONICS",
            "city", "İzmir",
            "minPrice", "1000",
            "maxPrice", "5000",
            "sort", "PRICE_DESC",
        )
    }
}
