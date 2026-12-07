package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import org.junit.Test

class ChatTest {
    private suspend fun HttpClient.start(token: String, listingId: Long): HttpResponse = post("/api/conversations") {
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(StartConversationRequest(listingId))
    }

    private suspend fun HttpClient.send(token: String, conversationId: Long, text: String): HttpResponse =
        post("/api/conversations/$conversationId/messages") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest(text))
        }

    @Test
    fun buyerAndSellerExchangeMessagesWithUnreadCounts() = serverTest { env ->
        val seller = env.client.register("Satıcı")
        val buyer = env.client.register("Alıcı")
        val listing = env.client.createListing(seller.token, listingRequest(title = "Retro radyo"))

        val conversation = env.client.start(buyer.token, listing.id).body<ConversationDto>()
        assertThat(conversation.otherUserName).isEqualTo("Satıcı")
        assertThat(conversation.listingTitle).isEqualTo("Retro radyo")
        // Starting again reuses the same conversation.
        assertThat(env.client.start(buyer.token, listing.id).body<ConversationDto>().id).isEqualTo(conversation.id)

        assertThat(env.client.send(buyer.token, conversation.id, "  Merhaba!  ").status).isEqualTo(HttpStatusCode.Created)
        env.client.send(buyer.token, conversation.id, "Pazarlık olur mu?")

        val sellerInbox = env.client.get("/api/conversations") { bearerAuth(seller.token) }.body<List<ConversationDto>>()
        assertThat(sellerInbox.single().unreadCount).isEqualTo(2)
        assertThat(sellerInbox.single().otherUserName).isEqualTo("Alıcı")
        assertThat(sellerInbox.single().lastMessage).isEqualTo("Pazarlık olur mu?")
        // The sender's own messages never count as unread.
        val buyerInbox = env.client.get("/api/conversations") { bearerAuth(buyer.token) }.body<List<ConversationDto>>()
        assertThat(buyerInbox.single().unreadCount).isEqualTo(0)

        val history = env.client.get("/api/conversations/${conversation.id}/messages") { bearerAuth(seller.token) }
            .body<List<MessageDto>>()
        assertThat(history.map { it.text }).containsExactly("Merhaba!", "Pazarlık olur mu?").inOrder()

        val afterRead = env.client.get("/api/conversations") { bearerAuth(seller.token) }.body<List<ConversationDto>>()
        assertThat(afterRead.single().unreadCount).isEqualTo(0)
    }

    @Test
    fun historyPagesBackwards() = serverTest { env ->
        val seller = env.client.register()
        val buyer = env.client.register()
        val listing = env.client.createListing(seller.token)
        val conversation = env.client.start(buyer.token, listing.id).body<ConversationDto>()
        (1..5).forEach { env.client.send(buyer.token, conversation.id, "Mesaj $it") }

        val latest = env.client.get("/api/conversations/${conversation.id}/messages?limit=2") { bearerAuth(buyer.token) }
            .body<List<MessageDto>>()
        assertThat(latest.map { it.text }).containsExactly("Mesaj 4", "Mesaj 5").inOrder()
        val older = env.client.get("/api/conversations/${conversation.id}/messages?limit=2&before=${latest.first().id}") {
            bearerAuth(buyer.token)
        }.body<List<MessageDto>>()
        assertThat(older.map { it.text }).containsExactly("Mesaj 2", "Mesaj 3").inOrder()
    }

    @Test
    fun sellerCannotMessageThemself() = serverTest { env ->
        val seller = env.client.register()
        val listing = env.client.createListing(seller.token)
        assertThat(env.client.start(seller.token, listing.id).status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun outsidersCannotReadOrWrite() = serverTest { env ->
        val seller = env.client.register()
        val buyer = env.client.register()
        val outsider = env.client.register()
        val listing = env.client.createListing(seller.token)
        val conversation = env.client.start(buyer.token, listing.id).body<ConversationDto>()

        assertThat(env.client.get("/api/conversations/${conversation.id}/messages") { bearerAuth(outsider.token) }.status)
            .isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.send(outsider.token, conversation.id, "hi").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.get("/api/conversations") { bearerAuth(outsider.token) }.body<List<ConversationDto>>()).isEmpty()
    }

    @Test
    fun emptyMessagesAreRejected() = serverTest { env ->
        val seller = env.client.register()
        val buyer = env.client.register()
        val listing = env.client.createListing(seller.token)
        val conversation = env.client.start(buyer.token, listing.id).body<ConversationDto>()
        assertThat(env.client.send(buyer.token, conversation.id, "   ").status).isEqualTo(HttpStatusCode.UnprocessableEntity)
    }

    @Test
    fun newMessagesArePushedOverTheWebSocket() = serverTest { env ->
        val seller = env.client.register()
        val buyer = env.client.register()
        val listing = env.client.createListing(seller.token)
        val conversation = env.client.start(buyer.token, listing.id).body<ConversationDto>()

        env.client.webSocket("/api/ws", request = { bearerAuth(seller.token) }) {
            // Wait until the server has registered this socket before sending.
            withTimeout(5_000) {
                while (true) {
                    if (env.client.get("/health").status == HttpStatusCode.OK) break
                }
            }
            val sent = env.client.send(buyer.token, conversation.id, "Anlık mesaj").body<MessageDto>()
            val frame = withTimeout(5_000) { incoming.receive() }
            val event = TezgahJson.decodeFromString(ChatEvent.serializer(), (frame as Frame.Text).readText())
            assertThat(event).isEqualTo(ChatEvent.NewMessage(sent))
        }
    }

    @Test
    fun webSocketNeedsAToken() = serverTest { env ->
        val result = runCatching { env.client.webSocket("/api/ws") { incoming.receive() } }
        assertThat(result.isFailure).isTrue()
    }
}
