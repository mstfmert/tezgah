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
    fun cacheKeyIgnoresCaseTurkishLettersAndSpaces() {
        val a = ListingQuery(text = " Bisiklet ", city = "İZMİR")
        val b = ListingQuery(text = "bisiklet", city = "izmir")
        assertThat(a.cacheKey).isEqualTo(b.cacheKey)
    }

    @Test
    fun differentFiltersGiveDifferentKeys() {
        val keys = setOf(
            ListingQuery().cacheKey,
            ListingQuery(categoryId = "hobby.books").cacheKey,
            ListingQuery(sort = SortOrder.PRICE_ASC).cacheKey,
            ListingQuery(minPriceKurus = 100).cacheKey,
            ListingQuery(maxPriceKurus = 100).cacheKey,
            ListingQuery(district = "Kadıköy").cacheKey,
        )
        assertThat(keys).hasSize(6)
    }

    @Test
    fun allFiltersBecomeParameters() {
        val params = ListingQuery(
            text = "telefon",
            categoryId = "electronics",
            city = "İzmir",
            district = "Bornova",
            minPriceKurus = 1000,
            maxPriceKurus = 5000,
            sort = SortOrder.PRICE_DESC,
        ).toParameters()
        assertThat(params).containsExactly(
            "q", "telefon",
            "category", "electronics",
            "city", "İzmir",
            "district", "Bornova",
            "minPrice", "1000",
            "maxPrice", "5000",
            "sort", "PRICE_DESC",
        )
    }
}
