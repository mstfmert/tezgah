package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.IntegrityRequest
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.PhoneCodeCheck
import io.github.mstfmert.tezgah.shared.PhoneCodeRequest
import io.github.mstfmert.tezgah.shared.PhoneCodeSent
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.Test
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PhoneTest {
    private val number = "+905321234567"

    private suspend fun TestEnv.post(path: String, body: Any, token: String? = null): HttpResponse = client.post("/api/v1$path") {
        token?.let { bearerAuth(it) }
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun TestEnv.verify(token: String, phone: String = "0532 123 45 67"): MeDto {
        assertThat(post("/me/phone/code", PhoneCodeRequest(phone), token).status).isEqualTo(HttpStatusCode.Accepted)
        val code = sms.lastCode(number)!!
        val response = post("/me/phone", PhoneCodeCheck(phone, code), token)
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        return response.body()
    }

    private suspend fun HttpResponse.code() = body<ErrorResponse>().code

    @Test
    fun `a confirmed number shows on the account and as a badge on listings`() = serverTest { env ->
        val seller = env.register("Ayşe")
        val listing = env.createListing(seller.token)
        assertThat(env.client.get("/api/v1/listings/${listing.id}").body<ListingDto>().seller.phoneVerified).isFalse()

        val me = env.verify(seller.token)
        assertThat(me.phone).isEqualTo(number)
        assertThat(env.sms.sent.single().second).contains("kimseyle paylaşma")
        assertThat(env.client.get("/api/v1/listings/${listing.id}").body<ListingDto>().seller.phoneVerified).isTrue()

        val removed = env.client.delete("/api/v1/me/phone") { bearerAuth(seller.token) }.body<MeDto>()
        assertThat(removed.phone).isNull()
        assertThat(env.client.get("/api/v1/listings/${listing.id}").body<ListingDto>().seller.phoneVerified).isFalse()
    }

    @Test
    fun `wrong codes count, lock the code and expire it`() = serverTest { env ->
        val user = env.register()
        env.post("/me/phone/code", PhoneCodeRequest(number), user.token)
        val code = env.sms.lastCode(number)!!
        val wrong = if (code == "000000") "111111" else "000000"
        repeat(5) {
            val response = env.post("/me/phone", PhoneCodeCheck(number, wrong), user.token)
            assertThat(response.code()).isEqualTo("wrong_code")
        }
        // Five wrong guesses: even the right code no longer works.
        val locked = env.post("/me/phone", PhoneCodeCheck(number, code), user.token)
        assertThat(locked.status).isEqualTo(HttpStatusCode.Gone)

        env.clock.advance(61.seconds)
        env.post("/me/phone/code", PhoneCodeRequest(number), user.token)
        val fresh = env.sms.lastCode(number)!!
        env.clock.advance(6.minutes)
        assertThat(env.post("/me/phone", PhoneCodeCheck(number, fresh), user.token).code()).isEqualTo("code_expired")
    }

    @Test
    fun `codes are limited per number`() = serverTest { env ->
        val user = env.register()
        assertThat(env.post("/me/phone/code", PhoneCodeRequest(number), user.token).status).isEqualTo(HttpStatusCode.Accepted)
        val again = env.post("/me/phone/code", PhoneCodeRequest(number), user.token)
        assertThat(again.status).isEqualTo(HttpStatusCode.TooManyRequests)
        assertThat(again.code()).isEqualTo("code_cooldown")
        repeat(4) {
            env.clock.advance(61.seconds)
            assertThat(env.post("/me/phone/code", PhoneCodeRequest(number), user.token).status).isEqualTo(HttpStatusCode.Accepted)
        }
        env.clock.advance(61.seconds)
        assertThat(env.post("/me/phone/code", PhoneCodeRequest(number), user.token).code()).isEqualTo("too_many_codes")
        env.clock.advance(1.hours)
        assertThat(env.post("/auth/phone/code", PhoneCodeRequest(number)).status).isEqualTo(HttpStatusCode.Accepted)
    }

    @Test
    fun `only Turkish mobile numbers, and one account per number`() = serverTest { env ->
        val first = env.register()
        val second = env.register()
        assertThat(env.post("/me/phone/code", PhoneCodeRequest("0216 123 45 67"), first.token).status)
            .isEqualTo(HttpStatusCode.UnprocessableEntity)
        env.verify(first.token)
        assertThat(env.post("/me/phone/code", PhoneCodeRequest(number), second.token).code()).isEqualTo("phone_taken")
    }

    @Test
    fun `sign in with a confirmed number, without telling who has an account`() = serverTest { env ->
        val user = env.register("Mehmet")
        env.verify(user.token)
        env.clock.advance(61.seconds)

        val unknown = env.post("/auth/phone/code", PhoneCodeRequest("05559876543"))
        assertThat(unknown.status).isEqualTo(HttpStatusCode.Accepted)
        assertThat(unknown.body<PhoneCodeSent>().expiresAt).isGreaterThan(0L)
        assertThat(env.sms.sent.none { it.first == "+905559876543" }).isTrue()
        assertThat(env.post("/auth/phone/login", PhoneCodeCheck("05559876543", "123456")).code()).isEqualTo("wrong_code")

        assertThat(env.post("/auth/phone/code", PhoneCodeRequest(number)).status).isEqualTo(HttpStatusCode.Accepted)
        val code = env.sms.lastCode(number)!!
        val login = env.post("/auth/phone/login", PhoneCodeCheck(number, code))
        assertThat(login.status).isEqualTo(HttpStatusCode.OK)
        val auth = login.body<AuthResponse>()
        assertThat(auth.user.id).isEqualTo(user.user.id)
        assertThat(env.client.get("/api/v1/me") { bearerAuth(auth.token) }.status).isEqualTo(HttpStatusCode.OK)
        // A code works once.
        assertThat(env.post("/auth/phone/login", PhoneCodeCheck(number, code)).status).isEqualTo(HttpStatusCode.Gone)
    }

    @Test
    fun `an integrity check, when configured, guards sending codes`() = serverTest(
        // Like Play Integrity: the token is only good for the number it was made for.
        integrity = { token, hash -> token == "good" && hash == IntegrityRequest.phoneCode(number) },
    ) { env ->
        val refused = env.post("/auth/phone/code", PhoneCodeRequest(number))
        assertThat(refused.status).isEqualTo(HttpStatusCode.Forbidden)
        assertThat(refused.code()).isEqualTo("integrity_failed")
        val allowed = env.client.post("/api/v1/auth/phone/code") {
            header("X-Integrity-Token", "good")
            contentType(ContentType.Application.Json)
            setBody(PhoneCodeRequest(number))
        }
        assertThat(allowed.status).isEqualTo(HttpStatusCode.Accepted)
        val otherNumber = env.client.post("/api/v1/auth/phone/code") {
            header("X-Integrity-Token", "good")
            contentType(ContentType.Application.Json)
            setBody(PhoneCodeRequest("05329998877"))
        }
        assertThat(otherNumber.status).isEqualTo(HttpStatusCode.Forbidden)
    }

    @Test
    fun `deleting an account frees its number`() = serverTest { env ->
        val user = env.register()
        env.verify(user.token)
        env.services.db.tx { env.services.users.anonymize(this, java.util.UUID.fromString(user.user.id), env.clock.millis()) }
        env.clock.advance(61.seconds)
        val other = env.register()
        assertThat(env.post("/me/phone/code", PhoneCodeRequest(number), other.token).status).isEqualTo(HttpStatusCode.Accepted)
    }
}
