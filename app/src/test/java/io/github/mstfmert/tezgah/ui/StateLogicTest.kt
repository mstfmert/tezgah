package io.github.mstfmert.tezgah.ui

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.DefaultCatalog
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.ui.chat.mergedWith
import io.github.mstfmert.tezgah.ui.sell.SellDraft
import io.github.mstfmert.tezgah.ui.sell.errors
import io.github.mstfmert.tezgah.ui.sell.stepOf
import org.junit.Test

class StateLogicTest {
    private val catalog = DefaultCatalog.catalog
    private fun message(seq: Long, id: String = "m$seq") = MessageDto(id, conversationId = "c", seq = seq, senderId = "u", text = "t$seq", sentAt = seq)

    private val complete = SellDraft(
        photos = listOf("/photos/1.jpg"),
        title = "Masa lambası",
        description = "Az kullanıldı, çalışıyor",
        categoryId = "home.lighting",
        condition = ItemCondition.GOOD,
        price = "1.250,50",
        city = "İzmir",
    )

    @Test
    fun `chat merge drops duplicates and keeps sequence order`() {
        // The same message can arrive twice: once from the send response, once from the WebSocket push.
        val merged = listOf(message(1), message(3)).mergedWith(listOf(message(3), message(2), message(4)))
        assertThat(merged.map { it.seq }).containsExactly(1L, 2L, 3L, 4L).inOrder()
    }

    @Test
    fun `each step only reports its own missing fields`() {
        val empty = SellDraft()
        assertThat(empty.errors(0, catalog).map { it.field }).containsExactly("photos")
        assertThat(empty.errors(1, catalog).associate { it.field to it.rule }).containsAtLeast(
            "title", FieldError.Rule.REQUIRED,
            "description", FieldError.Rule.REQUIRED,
            "categoryId", FieldError.Rule.REQUIRED,
            "condition", FieldError.Rule.REQUIRED,
        )
        assertThat(empty.errors(2, catalog).associate { it.field to it.rule }).containsAtLeast(
            "price", FieldError.Rule.REQUIRED,
            "city", FieldError.Rule.REQUIRED,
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
        assertThat(bike.errors(1, catalog).all { stepOf(it.field) == 1 }).isTrue()
    }

    @Test
    fun `server field errors map back to the step that holds the field`() {
        assertThat(stepOf("photos")).isEqualTo(0)
        assertThat(stepOf("title")).isEqualTo(1)
        assertThat(stepOf("attributes.bike_type")).isEqualTo(1)
        assertThat(stepOf("price")).isEqualTo(2)
        assertThat(stepOf("city")).isEqualTo(2)
    }

    @Test
    fun `a typed price that is not a number is caught before publishing`() {
        assertThat(complete.copy(price = "abc").errors(2, catalog).map { it.field }).contains("price")
    }
}
