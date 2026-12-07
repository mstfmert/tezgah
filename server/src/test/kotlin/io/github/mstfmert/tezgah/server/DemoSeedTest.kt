package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.Test

class DemoSeedTest {
    @Test
    fun demoDataIsUsable() = serverTest(configure = { it.copy(seedDemoData = true) }) { env ->
        val page = env.client.get("/api/listings?limit=50").body<ListingPage>()
        assertThat(page.items.size).isAtLeast(20)
        assertThat(page.items.all { it.photoUrls.size == 1 }).isTrue()
        assertThat(env.client.get(page.items.first().photoUrls.first()).status).isEqualTo(HttpStatusCode.OK)

        val login = env.client.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("ayse@demo.tezgah", "demo1234"))
        }.body<AuthResponse>()
        val inbox = env.client.get("/api/conversations") { bearerAuth(login.token) }.body<List<ConversationDto>>()
        assertThat(inbox).hasSize(1)
        // Mehmet wrote last, so the seller Ayşe has one unread message.
        assertThat(inbox.single().unreadCount).isEqualTo(1)
    }
}
