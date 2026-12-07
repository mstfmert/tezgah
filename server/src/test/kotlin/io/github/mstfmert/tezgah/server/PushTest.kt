package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.PushTokenRequest
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.Test
import kotlin.time.Duration.Companion.minutes

class PushTest {
    private suspend fun TestEnv.registerToken(accessToken: String, token: String): HttpResponse = client.put("/api/v1/me/push-token") {
        bearerAuth(accessToken)
        contentType(ContentType.Application.Json)
        setBody(PushTokenRequest(token))
    }

    private suspend fun TestEnv.conversation(buyer: String, listingId: String) = client.post("/api/v1/conversations") {
        bearerAuth(buyer)
        contentType(ContentType.Application.Json)
        setBody(StartConversationRequest(listingId))
    }.body<ConversationDto>()

    private suspend fun TestEnv.send(token: String, conversationId: String, text: String, id: String) =
        client.post("/api/v1/conversations/$conversationId/messages") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest(text, id))
        }.body<MessageDto>()

    private val sellerDevice = "seller-device-token-0123456789"

    @Test
    fun `a new message notifies the other side once, without its text`() = serverTest { env ->
        val seller = env.register("Ayşe")
        val buyer = env.register("Mehmet")
        val listing = env.createListing(seller.token)
        assertThat(env.registerToken(seller.token, sellerDevice).status).isEqualTo(HttpStatusCode.NoContent)
        val conversation = env.conversation(buyer.token, listing.id)

        env.send(buyer.token, conversation.id, "Merhaba, IBAN'ımı yazıyorum", "m1")
        env.send(buyer.token, conversation.id, "Yarın uygun musun?", "m2")
        env.services.outbox.runOnce()

        // Two messages, one notification: a burst doesn't buzz the phone twice.
        val (token, push) = env.push.sent.single()
        assertThat(token).isEqualTo(sellerDevice)
        assertThat(push.title).isEqualTo("Mehmet")
        assertThat(push.body).contains(listing.title)
        assertThat(push.body).doesNotContain("IBAN")
        assertThat(push.data).containsExactly("type", "chat_message", "conversationId", conversation.id)
        assertThat(push.tag).isEqualTo(conversation.id)
    }

    @Test
    fun `signing out stops notifications to that device`() = serverTest { env ->
        val seller = env.register()
        val buyer = env.register()
        val listing = env.createListing(seller.token)
        env.registerToken(seller.token, sellerDevice)
        val conversation = env.conversation(buyer.token, listing.id)

        env.client.post("/api/v1/auth/logout") { bearerAuth(seller.token) }
        env.send(buyer.token, conversation.id, "Merhaba", "m1")
        env.services.outbox.runOnce()
        assertThat(env.push.sent).isEmpty()
    }

    @Test
    fun `uninstalled apps lose their token and late notifications are dropped`() = serverTest { env ->
        val seller = env.register()
        val buyer = env.register()
        val listing = env.createListing(seller.token)
        env.registerToken(seller.token, sellerDevice)
        env.push.gone += sellerDevice
        val conversation = env.conversation(buyer.token, listing.id)

        env.send(buyer.token, conversation.id, "Merhaba", "m1")
        env.services.outbox.runOnce()
        val left = env.services.db.read { queryOne("SELECT count(*) FROM push_tokens") { it.getLong(1) } }
        assertThat(left).isEqualTo(0)

        // A notification that waited too long (server down, say) isn't sent at all.
        env.push.gone.clear()
        env.registerToken(seller.token, sellerDevice)
        env.send(buyer.token, conversation.id, "Orada mısın?", "m2")
        env.clock.advance(11.minutes)
        env.services.outbox.runOnce()
        assertThat(env.push.sent).isEmpty()
    }

    @Test
    fun `tokens are checked and can be removed`() = serverTest { env ->
        val user = env.register()
        assertThat(env.registerToken(user.token, "short").status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.registerToken(user.token, "has space in it 0123456789").status).isEqualTo(HttpStatusCode.BadRequest)
        env.registerToken(user.token, sellerDevice)
        assertThat(env.client.delete("/api/v1/me/push-token") { bearerAuth(user.token) }.status).isEqualTo(HttpStatusCode.NoContent)
        val left = env.services.db.read { queryOne("SELECT count(*) FROM push_tokens") { it.getLong(1) } }
        assertThat(left).isEqualTo(0)
    }
}
