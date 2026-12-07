package io.github.mstfmert.tezgah.domain

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.DefaultCatalog
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import org.junit.Test

class ListingDraftTest {
    private val catalog = DefaultCatalog.catalog

    private val complete = ListingDraft(
        photos = listOf("/photos/1.jpg"),
        title = "Masa lambası",
        description = "Az kullanıldı, çalışıyor",
        categoryId = "home.lighting",
        condition = ItemCondition.GOOD,
        price = "1.250,50",
        city = "İzmir",
    )

    @Test
    fun `each step only reports its own missing fields`() {
        val empty = ListingDraft()
        assertThat(empty.errors(0, catalog).map { it.field }).containsExactly("photos")
        assertThat(empty.errors(1, catalog).associate { it.field to it.rule }).containsAtLeast(
            "title",
            FieldError.Rule.REQUIRED,
            "description",
            FieldError.Rule.REQUIRED,
            "categoryId",
            FieldError.Rule.REQUIRED,
            "condition",
            FieldError.Rule.REQUIRED,
        )
        assertThat(empty.errors(2, catalog).associate { it.field to it.rule }).containsAtLeast(
            "price",
            FieldError.Rule.REQUIRED,
            "city",
            FieldError.Rule.REQUIRED,
        )
    }

    @Test
    fun `a complete draft is valid and converts the price to kurus`() {
        for (step in 0..2) assertThat(complete.errors(step, catalog)).isEmpty()
        assertThat(complete.toRequest().priceKurus).isEqualTo(1250_50L)
    }

    @Test
    fun `required attributes of the chosen category are checked on the details step`() {
        val bike = complete.copy(categoryId = "sports.bikes")
        assertThat(bike.errors(1, catalog).map { it.field }).isNotEmpty()
        assertThat(bike.errors(1, catalog).all { ListingDraft.stepOf(it.field) == 1 }).isTrue()
    }

    @Test
    fun `server field errors map back to the step that holds the field`() {
        assertThat(ListingDraft.stepOf("photos")).isEqualTo(0)
        assertThat(ListingDraft.stepOf("title")).isEqualTo(1)
        assertThat(ListingDraft.stepOf("attributes.bike_type")).isEqualTo(1)
        assertThat(ListingDraft.stepOf("price")).isEqualTo(2)
        assertThat(ListingDraft.stepOf("city")).isEqualTo(2)
    }

    @Test
    fun `a typed price that is not a number is caught before publishing`() {
        assertThat(complete.copy(price = "abc").errors(2, catalog).map { it.field }).contains("price")
    }
}
