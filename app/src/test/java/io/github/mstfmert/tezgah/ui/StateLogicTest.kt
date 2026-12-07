package io.github.mstfmert.tezgah.ui

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.ui.chat.mergedWith
import io.github.mstfmert.tezgah.ui.sell.SellUiState
import org.junit.Test

class StateLogicTest {
    private fun message(id: Long, text: String = "m$id") = MessageDto(id, conversationId = 1, senderId = 2, text = text, sentAt = id)

    @Test
    fun `chat merge drops duplicates and keeps id order`() {
        // The same message can arrive twice: once from the send response, once from the WebSocket push.
        val merged = listOf(message(1), message(3)).mergedWith(listOf(message(3), message(2), message(4)))
        assertThat(merged.map { it.id }).containsExactly(1L, 2L, 3L, 4L).inOrder()
    }

    @Test
    fun `sell form shows no errors before the first publish attempt`() {
        assertThat(SellUiState().fieldErrors).isEmpty()
    }

    @Test
    fun `sell form flags every missing field after a publish attempt`() {
        val errors = SellUiState(showErrors = true).fieldErrors.associate { it.field to it.rule }
        assertThat(errors["title"]).isEqualTo(FieldError.Rule.REQUIRED)
        assertThat(errors["description"]).isEqualTo(FieldError.Rule.REQUIRED)
        assertThat(errors["price"]).isEqualTo(FieldError.Rule.REQUIRED)
        assertThat(errors["city"]).isEqualTo(FieldError.Rule.REQUIRED)
    }

    @Test
    fun `a complete sell form is valid and converts the price to kurus`() {
        val state = SellUiState(
            title = "Masa lambası",
            description = "Az kullanıldı, çalışıyor",
            price = "1.250,50",
            city = "İzmir",
            showErrors = true,
        )
        assertThat(state.fieldErrors).isEmpty()
        assertThat(state.toRequest().priceKurus).isEqualTo(1250_50L)
    }

    @Test
    fun `server field errors show next to the field`() {
        val state = SellUiState(
            title = "Masa lambası",
            description = "Az kullanıldı, çalışıyor",
            price = "100",
            city = "İzmir",
            showErrors = true,
            serverErrors = listOf(FieldError("title", FieldError.Rule.INVALID)),
        )
        assertThat(state.fieldErrors).containsExactly(FieldError("title", FieldError.Rule.INVALID))
    }
}
