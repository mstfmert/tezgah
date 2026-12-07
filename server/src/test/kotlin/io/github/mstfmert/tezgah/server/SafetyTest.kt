package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportRequest
import io.github.mstfmert.tezgah.shared.ReportTarget
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.UserDto
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.Test

class SafetyTest {
    private suspend fun TestEnv.report(token: String, target: ReportTarget, id: String, reason: ReportReason = ReportReason.SCAM) =
        client.post("/api/v1/reports") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(ReportRequest(target, id, reason, "Ön ödeme istedi"))
        }

    @Test
    fun `three different reporters hide a listing for review`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        val reporters = List(3) { env.register() }

        // The same person reporting twice counts once.
        assertThat(env.report(reporters[0].token, ReportTarget.LISTING, listing.id).status).isEqualTo(HttpStatusCode.Accepted)
        env.report(reporters[0].token, ReportTarget.LISTING, listing.id)
        env.report(reporters[1].token, ReportTarget.LISTING, listing.id)
        assertThat(env.client.get("/api/v1/listings").body<ListingPage>().items).hasSize(1)

        env.report(reporters[2].token, ReportTarget.LISTING, listing.id)
        assertThat(env.client.get("/api/v1/listings").body<ListingPage>().items).isEmpty()
        assertThat(env.client.get("/api/v1/listings/${listing.id}").status).isEqualTo(HttpStatusCode.NotFound)
        // The seller still sees it, marked as under review, and can't edit it.
        val own = env.client.get("/api/v1/listings/${listing.id}") { bearerAuth(seller.token) }.body<ListingDto>()
        assertThat(own.status).isEqualTo(ListingStatus.UNDER_REVIEW)
    }

    @Test
    fun `reports are checked`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        assertThat(env.report(seller.token, ReportTarget.LISTING, listing.id).status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.report(seller.token, ReportTarget.USER, seller.user.id).status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.report(seller.token, ReportTarget.LISTING, "not-a-uuid").status).isEqualTo(HttpStatusCode.BadRequest)
        assertThat(env.report(seller.token, ReportTarget.LISTING, "00000000-0000-7000-8000-000000000000").status).isEqualTo(HttpStatusCode.NotFound)
    }

    @Test
    fun `only people in a conversation can report its messages`() = serverTest { env ->
        val seller = env.register()
        val buyer = env.register()
        val stranger = env.register()
        val listing = env.createListing(seller.token)
        val conversation = env.client.post("/api/v1/conversations") {
            bearerAuth(buyer.token)
            contentType(ContentType.Application.Json)
            setBody(StartConversationRequest(listing.id))
        }.body<ConversationDto>()
        val message = env.client.post("/api/v1/conversations/${conversation.id}/messages") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest("Kaporayı gönder, ayırayım", "m1"))
        }.body<MessageDto>()
        assertThat(env.report(stranger.token, ReportTarget.MESSAGE, message.id).status).isEqualTo(HttpStatusCode.NotFound)
        assertThat(env.report(buyer.token, ReportTarget.MESSAGE, message.id).status).isEqualTo(HttpStatusCode.Accepted)
    }

    @Test
    fun `blocked users are listed`() = serverTest { env ->
        val me = env.register()
        val other = env.register("Rahatsız eden")
        env.client.put("/api/v1/blocks/${other.user.id}") { bearerAuth(me.token) }
        val blocked = env.client.get("/api/v1/me/blocks") { bearerAuth(me.token) }.body<List<UserDto>>()
        assertThat(blocked.map { it.displayName }).containsExactly("Rahatsız eden")
        assertThat(env.client.put("/api/v1/blocks/${me.user.id}") { bearerAuth(me.token) }.status).isEqualTo(HttpStatusCode.BadRequest)
    }
}
