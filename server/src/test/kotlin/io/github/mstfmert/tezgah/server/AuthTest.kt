package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.server.crypto.Crypto
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.RefreshRequest
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.SessionDto
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

class AuthTest {
    private suspend fun TestEnv.login(email: String, password: String = "password123", device: String = "Pixel 7") =
        client.post("/api/v1/auth/login") {
            contentType(ContentType.Application.Json)
            header("X-Device-Name", device)
            setBody(LoginRequest(email, password))
        }

    private suspend fun TestEnv.refresh(token: String) = client.post("/api/v1/auth/refresh") {
        contentType(ContentType.Application.Json)
        setBody(RefreshRequest(token))
    }

    @Test
    fun `register, then login with any letter case`() = serverTest { env ->
        val registered = env.register("Ayşe", "ayse@example.com")
        assertThat(registered.user.displayName).isEqualTo("Ayşe")
        val response = env.login("  AYSE@example.com ")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        assertThat(response.body<AuthResponse>().user.id).isEqualTo(registered.user.id)
    }

    @Test
    fun `duplicate email, wrong password and missing privacy notice are refused`() = serverTest { env ->
        env.register(email = "dup@example.com")
        val duplicate = env.client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(RegisterRequest("DUP@example.com", "password123", "Other", acceptedPrivacyNotice = true))
        }
        assertThat(duplicate.status).isEqualTo(HttpStatusCode.Conflict)
        assertThat(duplicate.body<ErrorResponse>().code).isEqualTo("email_taken")

        assertThat(env.login("dup@example.com", "wrong-password").status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(env.login("nobody@example.com").status).isEqualTo(HttpStatusCode.Unauthorized)

        val noConsent = env.client.post("/api/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(RegisterRequest("new@example.com", "password123", "New"))
        }
        assertThat(noConsent.status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(noConsent.body<ErrorResponse>().fields.map { it.field }).containsExactly("acceptedPrivacyNotice")
    }

    @Test
    fun `email is stored encrypted and looked up by a keyed hash`() = serverTest { env ->
        env.register(email = "secret.person@example.com")
        val (hash, encrypted) = env.services.db.read {
            queryOne("SELECT email_hash, email_enc FROM users") { it.getBytes(1) to it.getBytes(2) }!!
        }
        assertThat(String(encrypted, Charsets.ISO_8859_1)).doesNotContain("secret.person")
        assertThat(hash).isNotEqualTo(Crypto.sha256("secret.person@example.com".toByteArray()))
    }

    @Test
    fun `access tokens expire after 15 minutes and refresh tokens rotate`() = serverTest { env ->
        val auth = env.register()
        env.clock.advance(16.minutes)
        assertThat(env.client.get("/api/v1/me") { bearerAuth(auth.token) }.status).isEqualTo(HttpStatusCode.Unauthorized)

        val refreshed = env.refresh(auth.tokens.refreshToken)
        assertThat(refreshed.status).isEqualTo(HttpStatusCode.OK)
        val tokens = refreshed.body<AuthTokens>()
        assertThat(tokens.refreshToken).isNotEqualTo(auth.tokens.refreshToken)
        assertThat(env.client.get("/api/v1/me") { bearerAuth(tokens.accessToken) }.body<MeDto>().id).isEqualTo(auth.user.id)
    }

    @Test
    fun `reusing an old refresh token ends the session`() = serverTest { env ->
        val auth = env.register()
        val second = env.refresh(auth.tokens.refreshToken).body<AuthTokens>()

        // Someone replays the first token: the session is revoked, and even the newest token stops working.
        val replay = env.refresh(auth.tokens.refreshToken)
        assertThat(replay.status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(replay.body<ErrorResponse>().code).isEqualTo("session_revoked")
        assertThat(env.refresh(second.refreshToken).status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    @Test
    fun `refresh tokens expire after 60 idle days`() = serverTest { env ->
        val auth = env.register()
        env.clock.advance(61.days)
        assertThat(env.refresh(auth.tokens.refreshToken).status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    @Test
    fun `a refresh token or a forged token is never accepted as an access token`() = serverTest { env ->
        val auth = env.register()
        assertThat(env.client.get("/api/v1/me") { bearerAuth(auth.tokens.refreshToken) }.status).isEqualTo(HttpStatusCode.Unauthorized)
        val unsigned = auth.token.substringBeforeLast('.') + "."
        assertThat(env.client.get("/api/v1/me") { bearerAuth(unsigned) }.status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(env.client.get("/api/v1/me").status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    @Test
    fun `sessions can be listed and ended one by one or all at once`() = serverTest { env ->
        val auth = env.register(email = "multi@example.com")
        val phone = env.login("multi@example.com", device = "Pixel 7").body<AuthResponse>()
        val tablet = env.login("multi@example.com", device = "Galaxy Tab").body<AuthResponse>()

        val sessions = env.client.get("/api/v1/me/sessions") { bearerAuth(phone.token) }.body<List<SessionDto>>()
        assertThat(sessions).hasSize(3)
        assertThat(sessions.single { it.current }.deviceName).isEqualTo("Pixel 7")

        val tabletSession = sessions.single { it.deviceName == "Galaxy Tab" }
        assertThat(env.client.delete("/api/v1/me/sessions/${tabletSession.id}") { bearerAuth(phone.token) }.status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.refresh(tablet.tokens.refreshToken).status).isEqualTo(HttpStatusCode.Unauthorized)

        assertThat(env.client.post("/api/v1/auth/logout-all") { bearerAuth(phone.token) }.status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.refresh(phone.tokens.refreshToken).status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(env.refresh(auth.tokens.refreshToken).status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    @Test
    fun `logout ends only the current session`() = serverTest { env ->
        val first = env.register(email = "two@example.com")
        val second = env.login("two@example.com").body<AuthResponse>()
        assertThat(env.client.post("/api/v1/auth/logout") { bearerAuth(second.token) }.status).isEqualTo(HttpStatusCode.NoContent)
        assertThat(env.refresh(second.tokens.refreshToken).status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(env.refresh(first.tokens.refreshToken).status).isEqualTo(HttpStatusCode.OK)
    }

    @Test
    fun `login is rate limited per client`() = serverTest(configure = { it.copy(authRequestsPerMinute = 3) }) { env ->
        repeat(3) { env.login("someone@example.com") }
        assertThat(env.login("someone@example.com").status).isEqualTo(HttpStatusCode.TooManyRequests)
    }
}
