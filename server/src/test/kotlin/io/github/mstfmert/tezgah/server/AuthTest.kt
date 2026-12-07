package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.UserDto
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import org.junit.Test

class AuthTest {
    private suspend fun io.ktor.client.HttpClient.login(email: String, password: String) = post("/api/auth/login") {
        contentType(ContentType.Application.Json)
        setBody(LoginRequest(email, password))
    }

    @Test
    fun registerThenLoginAndReadProfile() = serverTest { env ->
        val registered = env.client.register("Ayşe", "ayse@example.com")
        assertThat(registered.user.displayName).isEqualTo("Ayşe")

        val login = env.client.login("AYSE@example.com ", "password123")
        assertThat(login.status).isEqualTo(HttpStatusCode.OK)
        val token = login.body<AuthResponse>().token

        val me = env.client.get("/api/me") { bearerAuth(token) }.body<UserDto>()
        assertThat(me.id).isEqualTo(registered.user.id)
    }

    @Test
    fun duplicateEmailIsRejected() = serverTest { env ->
        env.client.register(email = "dup@example.com")
        val response = env.client.post("/api/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(RegisterRequest("Dup@Example.com", "password123", "Other"))
        }
        assertThat(response.status).isEqualTo(HttpStatusCode.Conflict)
        assertThat(response.body<ErrorResponse>().code).isEqualTo("email_taken")
    }

    @Test
    fun invalidRegistrationReturnsFieldErrors() = serverTest { env ->
        val response = env.client.post("/api/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(RegisterRequest("nope", "short", "A"))
        }
        assertThat(response.status).isEqualTo(HttpStatusCode.UnprocessableEntity)
        assertThat(response.body<ErrorResponse>().fields.map { it.field })
            .containsExactly("email", "password", "displayName")
    }

    @Test
    fun wrongPasswordAndUnknownEmailLookTheSame() = serverTest { env ->
        env.client.register(email = "real@example.com")
        val wrong = env.client.login("real@example.com", "wrong-password")
        val unknown = env.client.login("ghost@example.com", "password123")
        assertThat(wrong.status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(unknown.status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(wrong.body<ErrorResponse>()).isEqualTo(unknown.body<ErrorResponse>())
    }

    @Test
    fun protectedRoutesNeedAValidToken() = serverTest { env ->
        assertThat(env.client.get("/api/me").status).isEqualTo(HttpStatusCode.Unauthorized)
        assertThat(env.client.get("/api/me") { bearerAuth("garbage") }.status).isEqualTo(HttpStatusCode.Unauthorized)
    }

    @Test
    fun malformedJsonIsABadRequest() = serverTest { env ->
        val response = env.client.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody("{not json")
        }
        assertThat(response.status).isEqualTo(HttpStatusCode.BadRequest)
    }

    @Test
    fun loginIsRateLimited() = serverTest(configure = { it.copy(authRequestsPerMinute = 3) }) { env ->
        val statuses = (1..4).map { env.client.login("x@example.com", "password123").status }
        assertThat(statuses.take(3)).containsNoneOf(HttpStatusCode.TooManyRequests, HttpStatusCode.OK)
        assertThat(statuses.last()).isEqualTo(HttpStatusCode.TooManyRequests)
    }
}
