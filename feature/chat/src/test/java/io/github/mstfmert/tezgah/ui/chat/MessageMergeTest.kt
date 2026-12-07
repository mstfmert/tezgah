package io.github.mstfmert.tezgah.ui.chat

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.MessageDto
import org.junit.Test

class MessageMergeTest {
    private fun message(seq: Long, id: String = "m$seq") = MessageDto(id, conversationId = "c", seq = seq, senderId = "u", text = "t$seq", sentAt = seq)

    @Test
    fun `chat merge drops duplicates and keeps sequence order`() {
        // The same message can arrive twice: once from the send response, once from the WebSocket push.
        val merged = listOf(message(1), message(3)).mergedWith(listOf(message(3), message(2), message(4)))
        assertThat(merged.map { it.seq }).containsExactly(1L, 2L, 3L, 4L).inOrder()
    }
}
