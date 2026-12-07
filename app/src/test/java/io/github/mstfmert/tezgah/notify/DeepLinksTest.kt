package io.github.mstfmert.tezgah.notify

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DeepLinksTest {
    @Test
    fun `a new-message push opens its conversation`() {
        val id = "0192f1a0-0000-7000-8000-000000000001"
        assertThat(DeepLinks.conversationFromPush("chat_message", id)).isEqualTo(id)
        assertThat(DeepLinks.chat(id)).isEqualTo("tezgah://chat/$id")
    }

    @Test
    fun `other pushes and odd ids open nothing`() {
        assertThat(DeepLinks.conversationFromPush("promo", "abc")).isNull()
        assertThat(DeepLinks.conversationFromPush(null, "abc")).isNull()
        assertThat(DeepLinks.conversationFromPush("chat_message", null)).isNull()
        assertThat(DeepLinks.conversationFromPush("chat_message", "")).isNull()
        // Anything that could change the link's path or add a query is refused.
        assertThat(DeepLinks.conversationFromPush("chat_message", "../account")).isNull()
        assertThat(DeepLinks.conversationFromPush("chat_message", "abc?x=1")).isNull()
        assertThat(DeepLinks.conversationFromPush("chat_message", "a".repeat(65))).isNull()
    }
}
