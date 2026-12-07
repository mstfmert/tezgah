package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.MessageKind
import io.github.mstfmert.tezgah.shared.OfferStatus
import io.github.mstfmert.tezgah.shared.ReadRequest
import io.github.mstfmert.tezgah.shared.RefreshRequest
import io.github.mstfmert.tezgah.shared.RespondOfferRequest
import io.github.mstfmert.tezgah.shared.SafetyFlag
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.SendOfferRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.SystemMessageCode
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.github.mstfmert.tezgah.shared.WsTicketDto
import io.github.mstfmert.tezgah.shared.offerStatuses
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import org.junit.Test
import java.util.UUID
import kotlin.time.Duration.Companion.hours

class ChatTest {
    private class Setup(val seller: AuthResponse, val buyer: AuthResponse, val listingId: String, val conversation: ConversationDto)

    private suspend fun TestEnv.setup(): Setup {
        val seller = register("Satıcı")
        val buyer = register("Alıcı")
        val listing = createListing(seller.token)
        return Setup(seller, buyer, listing.id, start(buyer.token, listing.id).body())
    }

    private suspend fun TestEnv.start(token: String, listingId: String) = client.post("/api/v1/conversations") {
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(StartConversationRequest(listingId))
    }

    private suspend fun TestEnv.send(token: String, conversationId: String, text: String, clientId: String = UUID.randomUUID().toString()): HttpResponse =
        client.post("/api/v1/conversations/$conversationId/messages") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest(text, clientId))
        }

    private suspend fun TestEnv.messages(token: String, conversationId: String, query: String = "") =
        client.get("/api/v1/conversations/$conversationId/messages$query") { bearerAuth(token) }.body<List<MessageDto>>()

    @Test
    fun `a new conversation starts with safety tips from the server`() = serverTest { env ->
        val s = env.setup()
        assertThat(s.conversation.isSeller).isFalse()
        assertThat(s.conversation.otherUser.displayName).isEqualTo("Satıcı")
        val first = env.messages(s.buyer.token, s.conversation.id).single()
        assertThat(first.seq).isEqualTo(1)
        assertThat(first.kind).isEqualTo(MessageKind.SYSTEM)
        assertThat(first.systemCode).isEqualTo(SystemMessageCode.SAFETY_TIPS)
        assertThat(first.senderId).isNull()

        // Starting again returns the same conversation.
        assertThat(env.start(s.buyer.token, s.listingId).body<ConversationDto>().id).isEqualTo(s.conversation.id)
        assertThat(env.start(s.seller.token, s.listingId).status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun `messages get sequence numbers and a retried send is not duplicated`() = serverTest { env ->
        val s = env.setup()
        val first = env.send(s.buyer.token, s.conversation.id, "Merhaba, hâlâ satışta mı?", clientId = "c-1")
        assertThat(first.status).isEqualTo(HttpStatusCode.Created)
        val retry = env.send(s.buyer.token, s.conversation.id, "Merhaba, hâlâ satışta mı?", clientId = "c-1")
        assertThat(retry.body<MessageDto>().id).isEqualTo(first.body<MessageDto>().id)
        env.send(s.seller.token, s.conversation.id, "Evet, satışta.")

        val all = env.messages(s.seller.token, s.conversation.id)
        assertThat(all.map { it.seq }).containsExactly(1L, 2L, 3L).inOrder()
        assertThat(env.messages(s.buyer.token, s.conversation.id, "?afterSeq=2").map { it.text }).containsExactly("Evet, satışta.")
        assertThat(env.messages(s.buyer.token, s.conversation.id, "?beforeSeq=3&limit=1").map { it.seq }).containsExactly(2L)
    }

    @Test
    fun `message text is encrypted in the database`() = serverTest { env ->
        val s = env.setup()
        env.send(s.buyer.token, s.conversation.id, "Gizli buluşma yeri: Moda sahili")
        val stored = env.services.db.read {
            query("SELECT ciphertext FROM messages WHERE ciphertext IS NOT NULL") { it.getBytes(1) }
        }.single()
        assertThat(String(stored, Charsets.ISO_8859_1)).doesNotContain("Moda")
        assertThat(env.messages(s.seller.token, s.conversation.id).last().text).isEqualTo("Gizli buluşma yeri: Moda sahili")
    }

    @Test
    fun `outsiders can't read or write a conversation`() = serverTest { env ->
        val s = env.setup()
        val stranger = env.register()
        assertThat(env.client.get("/api/v1/conversations/${s.conversation.id}/messages") { bearerAuth(stranger.token) }.status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.send(stranger.token, s.conversation.id, "selam").status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.client.get("/api/v1/conversations/${s.conversation.id}") { bearerAuth(stranger.token) }.status).isEqualTo(HttpStatusCode.NotFound)
    }

    @Test
    fun `unread counts and read receipts`() = serverTest { env ->
        val s = env.setup()
        env.send(s.buyer.token, s.conversation.id, "Bir")
        env.send(s.buyer.token, s.conversation.id, "İki")
        fun List<ConversationDto>.unread() = single().unreadCount
        // Seller has the safety tips and two messages unread; the buyer has only the tips.
        assertThat(env.client.get("/api/v1/conversations") { bearerAuth(s.seller.token) }.body<List<ConversationDto>>().unread()).isEqualTo(3)
        assertThat(env.client.get("/api/v1/conversations") { bearerAuth(s.buyer.token) }.body<List<ConversationDto>>().unread()).isEqualTo(0)

        env.client.post("/api/v1/conversations/${s.conversation.id}/read") {
            bearerAuth(s.seller.token)
            contentType(ContentType.Application.Json)
            setBody(ReadRequest(99))
        }
        val list = env.client.get("/api/v1/conversations") { bearerAuth(s.seller.token) }.body<List<ConversationDto>>()
        assertThat(list.unread()).isEqualTo(0)
        assertThat(list.single().lastMessage).isEqualTo("İki")
        assertThat(list.single().isSeller).isTrue()
    }

    @Test
    fun `risky messages are flagged for the recipient`() = serverTest { env ->
        val s = env.setup()
        val message = env.send(s.seller.token, s.conversation.id, "Kapora için IBAN: TR33 0006 1005 1978 6457 8413 26, WhatsApp'tan yaz").body<MessageDto>()
        assertThat(message.safety).containsExactly(SafetyFlag.BANK_DETAILS, SafetyFlag.OFF_PLATFORM, SafetyFlag.ADVANCE_PAYMENT)
        assertThat(env.messages(s.buyer.token, s.conversation.id).last().safety).isEqualTo(message.safety)
    }

    @Test
    fun `new accounts can't send links for a day`() = serverTest { env ->
        val seller = env.register()
        val fresh = env.register(aged = false)
        val listing = env.createListing(seller.token)
        val conversation = env.start(fresh.token, listing.id).body<ConversationDto>()
        val blocked = env.send(fresh.token, conversation.id, "Ödeme için şuraya gir: guvenli-odeme.xyz/pay")
        assertThat(blocked.status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(blocked.body<ErrorResponse>().code).isEqualTo("links_restricted")
        assertThat(env.send(fresh.token, conversation.id, "Merhaba").status).isEqualTo(HttpStatusCode.Created)

        env.clock.advance(25.hours)
        val tokens = env.client.post("/api/v1/auth/refresh") {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(fresh.tokens.refreshToken))
        }.body<AuthTokens>()
        assertThat(env.send(tokens.accessToken, conversation.id, "Ödeme için şuraya gir: guvenli-odeme.xyz/pay").status).isEqualTo(HttpStatusCode.Created)
    }

    @Test
    fun `blocking stops messages both ways`() = serverTest { env ->
        val s = env.setup()
        env.client.put("/api/v1/blocks/${s.buyer.user.id}") { bearerAuth(s.seller.token) }
        assertThat(env.send(s.buyer.token, s.conversation.id, "Merhaba?").status).isEqualTo(HttpStatusCode.Forbidden)
        assertThat(env.send(s.seller.token, s.conversation.id, "Merhaba?").status).isEqualTo(HttpStatusCode.Forbidden)
        val forBuyer = env.client.get("/api/v1/conversations") { bearerAuth(s.buyer.token) }.body<List<ConversationDto>>().single()
        assertThat(forBuyer.blockedMe).isTrue()

        env.client.delete("/api/v1/blocks/${s.buyer.user.id}") { bearerAuth(s.seller.token) }
        assertThat(env.send(s.buyer.token, s.conversation.id, "Merhaba?").status).isEqualTo(HttpStatusCode.Created)
    }

    @Test
    fun `listing changes appear as system messages`() = serverTest { env ->
        val s = env.setup()
        env.client.patch("/api/v1/listings/${s.listingId}") {
            bearerAuth(s.seller.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(priceKurus = 50_000))
        }
        env.client.patch("/api/v1/listings/${s.listingId}") {
            bearerAuth(s.seller.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(status = ListingStatus.SOLD))
        }
        env.client.delete("/api/v1/listings/${s.listingId}") { bearerAuth(s.seller.token) }
        val codes = env.messages(s.buyer.token, s.conversation.id).mapNotNull { it.systemCode }
        assertThat(codes).containsExactly(
            SystemMessageCode.SAFETY_TIPS,
            SystemMessageCode.LISTING_PRICE_CHANGED,
            SystemMessageCode.LISTING_SOLD,
            SystemMessageCode.LISTING_REMOVED,
        ).inOrder()
        val conversation = env.client.get("/api/v1/conversations/${s.conversation.id}") { bearerAuth(s.buyer.token) }.body<ConversationDto>()
        assertThat(conversation.listingStatus).isEqualTo(ListingStatus.REMOVED)
        // No new conversations about a sold or removed listing.
        val other = env.register()
        assertThat(env.start(other.token, s.listingId).status).isEqualTo(HttpStatusCode.NotFound)
    }

    @Test
    fun `websocket needs a one-time ticket and pushes new messages`() = serverTest { env ->
        val s = env.setup()
        val ticket = env.client.post("/api/v1/ws-ticket") { bearerAuth(s.seller.token) }.body<WsTicketDto>()

        env.client.webSocket("/api/v1/ws?ticket=${ticket.ticket}") {
            env.send(s.buyer.token, s.conversation.id, "Canlı mesaj")
            val frame = withTimeout(5_000) { incoming.receive() } as Frame.Text
            val event = TezgahJson.decodeFromString(ChatEvent.serializer(), frame.readText()) as ChatEvent.NewMessage
            assertThat(event.message.text).isEqualTo("Canlı mesaj")
        }
        // The same ticket can't be used twice, and a made-up one is refused.
        for (bad in listOf(ticket.ticket, "made-up")) {
            env.client.webSocket("/api/v1/ws?ticket=$bad") {
                assertThat(closeReason.await()?.knownReason).isEqualTo(CloseReason.Codes.VIOLATED_POLICY)
            }
        }
    }

    @Test
    fun `revoked sessions can't get websocket tickets`() = serverTest { env ->
        val s = env.setup()
        env.client.post("/api/v1/auth/logout") { bearerAuth(s.seller.token) }
        assertThat(env.client.post("/api/v1/ws-ticket") { bearerAuth(s.seller.token) }.status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    private suspend fun TestEnv.offer(token: String, conversationId: String, amount: Long, clientId: String = UUID.randomUUID().toString()): HttpResponse =
        client.post("/api/v1/conversations/$conversationId/offers") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(SendOfferRequest(amount, clientId))
        }

    private suspend fun TestEnv.answer(token: String, conversationId: String, offerId: String, accept: Boolean): HttpResponse =
        client.post("/api/v1/conversations/$conversationId/offers/$offerId/respond") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(RespondOfferRequest(accept))
        }

    @Test
    fun `the buyer offers and the seller accepts once`() = serverTest { env ->
        val s = env.setup()
        val response = env.offer(s.buyer.token, s.conversation.id, 85_000, clientId = "o-1")
        assertThat(response.status).isEqualTo(HttpStatusCode.Created)
        val offer = response.body<MessageDto>()
        assertThat(offer.kind).isEqualTo(MessageKind.OFFER)
        assertThat(offer.amountKurus).isEqualTo(85_000)
        // A retried offer is the same message.
        assertThat(env.offer(s.buyer.token, s.conversation.id, 85_000, clientId = "o-1").body<MessageDto>().id).isEqualTo(offer.id)

        assertThat(env.answer(s.buyer.token, s.conversation.id, offer.id, accept = true).status).isEqualTo(HttpStatusCode.Forbidden)
        val accepted = env.answer(s.seller.token, s.conversation.id, offer.id, accept = true).body<MessageDto>()
        assertThat(accepted.systemCode).isEqualTo(SystemMessageCode.OFFER_ACCEPTED)
        assertThat(accepted.replyTo).isEqualTo(offer.id)
        assertThat(accepted.amountKurus).isEqualTo(85_000)
        assertThat(env.answer(s.seller.token, s.conversation.id, offer.id, accept = false).body<ErrorResponse>().code).isEqualTo("offer_closed")

        val history = env.messages(s.seller.token, s.conversation.id)
        assertThat(offerStatuses(history)).containsExactly(offer.id, OfferStatus.ACCEPTED)
        val preview = env.client.get("/api/v1/conversations") { bearerAuth(s.buyer.token) }.body<List<ConversationDto>>().single()
        assertThat(preview.lastSystemCode).isEqualTo(SystemMessageCode.OFFER_ACCEPTED)
        assertThat(preview.lastAmountKurus).isEqualTo(85_000)
    }

    @Test
    fun `a newer offer replaces the pending one, which can't be accepted`() = serverTest { env ->
        val s = env.setup()
        val first = env.offer(s.buyer.token, s.conversation.id, 70_000).body<MessageDto>()
        val second = env.offer(s.buyer.token, s.conversation.id, 80_000).body<MessageDto>()
        assertThat(env.answer(s.seller.token, s.conversation.id, first.id, accept = true).status).isEqualTo(HttpStatusCode.Conflict)
        assertThat(env.answer(s.seller.token, s.conversation.id, second.id, accept = false).status).isEqualTo(HttpStatusCode.OK)
        val statuses = offerStatuses(env.messages(s.buyer.token, s.conversation.id))
        assertThat(statuses).containsExactly(first.id, OfferStatus.SUPERSEDED, second.id, OfferStatus.DECLINED)
    }

    @Test
    fun `offers are checked against the listing`() = serverTest { env ->
        val s = env.setup()
        assertThat(env.offer(s.seller.token, s.conversation.id, 80_000).status).isEqualTo(HttpStatusCode.Forbidden)
        // At or above the price, or a lowball under 20%, is rejected.
        assertThat(env.offer(s.buyer.token, s.conversation.id, 100_000).status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(env.offer(s.buyer.token, s.conversation.id, 19_999).status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(env.offer(s.buyer.token, s.conversation.id, 20_000).status).isEqualTo(HttpStatusCode.Created)

        env.client.patch("/api/v1/listings/${s.listingId}") {
            bearerAuth(s.seller.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateListingRequest(negotiable = false))
        }
        assertThat(env.offer(s.buyer.token, s.conversation.id, 90_000).body<ErrorResponse>().code).isEqualTo("fixed_price")
        val outsider = env.register()
        assertThat(env.offer(outsider.token, s.conversation.id, 90_000).status).isEqualTo(HttpStatusCode.NotFound)
    }
}
