package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.DeleteAccountRequest
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.SystemMessageCode
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.parameters
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import kotlin.time.Duration.Companion.days

class AccountTest {
    @Test
    fun `profile shows the private email only to its owner and can be edited`() = serverTest { env ->
        val auth = env.register("Ali", "ali@example.com")
        val me = env.client.get("/api/v1/me") { bearerAuth(auth.token) }.body<MeDto>()
        assertThat(me.email).isEqualTo("ali@example.com")
        assertThat(me.marketingConsent).isFalse()

        val updated = env.client.patch("/api/v1/me") {
            bearerAuth(auth.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateMeRequest(displayName = "Ali V.", marketingConsent = true))
        }.body<MeDto>()
        assertThat(updated.displayName).isEqualTo("Ali V.")
        assertThat(updated.marketingConsent).isTrue()

        val publicProfile = env.client.get("/api/v1/users/${auth.user.id}").bodyAsText()
        assertThat(publicProfile).doesNotContain("ali@example.com")
    }

    @Test
    fun `deleting an account needs the password and erases personal data`() = serverTest { env ->
        val seller = env.register("Satıcı", "seller@example.com")
        val buyer = env.register("Alıcı")
        val listing = env.createListing(seller.token)
        env.client.uploadPhoto(seller.token, listing.id, jpeg())
        env.client.put("/api/v1/favorites/${listing.id}") { bearerAuth(buyer.token) }
        val conversation = env.client.post("/api/v1/conversations") {
            bearerAuth(buyer.token)
            contentType(ContentType.Application.Json)
            setBody(StartConversationRequest(listing.id))
        }.body<ConversationDto>()
        env.client.post("/api/v1/conversations/${conversation.id}/messages") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest("Akşam 7'de uygun", "m1"))
        }

        val wrong = env.client.delete("/api/v1/me") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(DeleteAccountRequest("wrong-password"))
        }
        assertThat(wrong.status).isEqualTo(HttpStatusCode.Forbidden)

        val deleted = env.client.delete("/api/v1/me") {
            bearerAuth(seller.token)
            contentType(ContentType.Application.Json)
            setBody(DeleteAccountRequest("password123"))
        }
        assertThat(deleted.status).isEqualTo(HttpStatusCode.NoContent)

        // Can't sign in, listing is gone, the email can be used again.
        val login = env.client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("seller@example.com", "password123"))
        }
        assertThat(login.status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(env.client.get("/api/v1/listings").body<ListingPage>().items).isEmpty()
        assertThat(env.client.get("/api/v1/me/favorites") { bearerAuth(buyer.token) }.body<List<io.github.mstfmert.tezgah.shared.ListingDto>>()).isEmpty()
        env.register(email = "seller@example.com")

        // The buyer keeps the conversation, with a removed listing and an anonymous partner.
        val seen = env.client.get("/api/v1/conversations/${conversation.id}") { bearerAuth(buyer.token) }.body<ConversationDto>()
        assertThat(seen.otherUser.displayName).isEqualTo("Silinmiş hesap")
        val messages = env.client.get("/api/v1/conversations/${conversation.id}/messages") { bearerAuth(buyer.token) }.body<List<MessageDto>>()
        assertThat(messages.last().systemCode).isEqualTo(SystemMessageCode.LISTING_REMOVED)
        assertThat(messages.single { it.text.isNotEmpty() }.text).isEqualTo("Akşam 7'de uygun")

        // Photo files are deleted; after the retention period the message text is erased too.
        env.services.outbox.runOnce()
        assertThat(env.services.media.localFile("p/00/x_l.jpg")).isNull()
        env.clock.advance(181.days)
        env.services.outbox.runOnce()
        val buyerToken = env.client.post("/api/v1/auth/refresh") {
            contentType(ContentType.Application.Json)
            setBody(io.github.mstfmert.tezgah.shared.RefreshRequest(buyer.tokens.refreshToken))
        }
        // The buyer's own refresh token expired after 60 idle days; check the database directly.
        assertThat(buyerToken.status).isEqualTo(HttpStatusCode.Unauthorized)
        val remaining = env.services.db.read { queryOne("SELECT count(*) FROM messages WHERE ciphertext IS NOT NULL") { it.getInt(1) } }
        assertThat(remaining).isEqualTo(0)
    }

    @Test
    fun `the data export contains the account, listings and messages`() = serverTest { env ->
        val seller = env.register("Satıcı", "export@example.com")
        val buyer = env.register("Alıcı")
        val listing = env.createListing(seller.token)
        val conversation = env.client.post("/api/v1/conversations") {
            bearerAuth(buyer.token)
            contentType(ContentType.Application.Json)
            setBody(StartConversationRequest(listing.id))
        }.body<ConversationDto>()
        env.client.post("/api/v1/conversations/${conversation.id}/messages") {
            bearerAuth(buyer.token)
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest("İndirime açık mısınız?", "m1"))
        }

        val response = env.client.post("/api/v1/me/export") { bearerAuth(seller.token) }
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        assertThat(response.headers[HttpHeaders.ContentDisposition]).contains("tezgah-data.json")
        val json = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertThat(json.getValue("account").jsonObject.getValue("email").jsonPrimitive.content).isEqualTo("export@example.com")
        assertThat(json.getValue("listings").jsonArray).hasSize(1)
        assertThat(response.bodyAsText()).contains("İndirime açık mısınız?")
        assertThat(json.getValue("sessions").jsonArray).hasSize(1)
    }

    @Test
    fun `accounts can be deleted from the web page too`() = serverTest { env ->
        env.register(email = "web@example.com")
        assertThat(env.client.get("/account/delete").bodyAsText()).contains("Hesabımı kalıcı olarak sil")
        val wrong = env.client.submitForm(
            "/account/delete",
            parameters {
                append("email", "web@example.com")
                append("password", "nope")
            },
        )
        assertThat(wrong.status).isEqualTo(HttpStatusCode.Unauthorized)
        val ok = env.client.submitForm(
            "/account/delete",
            parameters {
                append("email", "web@example.com")
                append("password", "password123")
            },
        )
        assertThat(ok.status).isEqualTo(HttpStatusCode.OK)
        val login = env.client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("web@example.com", "password123"))
        }
        assertThat(login.body<ErrorResponse>().code).isEqualTo("invalid_credentials")
    }
}
