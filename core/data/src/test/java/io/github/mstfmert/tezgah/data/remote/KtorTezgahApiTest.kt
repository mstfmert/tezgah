package io.github.mstfmert.tezgah.data.remote

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.MockApi
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.refreshed
import io.github.mstfmert.tezgah.respondJson
import io.github.mstfmert.tezgah.respondJsonText
import io.github.mstfmert.tezgah.session
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.SortOrder
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test

class KtorTezgahApiTest {
    private val unauthorized = """{"code":"session_expired","message":"Sign in again"}"""

    @Test
    fun `sends the access token and the query as parameters under api v1`() = runTest {
        val mock = MockApi(InMemorySessionStore(session())) { respondJson(ListingPage.serializer(), ListingPage(listOf(listing("a")), "c2")) }

        val page = mock.api.listings(
            ListingQuery(text = "bisiklet", categoryId = "sports.bikes", sort = SortOrder.PRICE_ASC, attributes = mapOf("wheel_size" to "26\"")),
            cursor = "c1",
            limit = 20,
        )

        assertThat(page.items.single().id).isEqualTo("a")
        assertThat(page.nextCursor).isEqualTo("c2")
        val request = mock.requests.single()
        assertThat(request.headers[HttpHeaders.Authorization]).isEqualTo("Bearer access-1")
        assertThat(request.headers["X-Device-Name"]).isEqualTo("Android")
        assertThat(request.url.encodedPath).isEqualTo("/api/v1/listings")
        assertThat(request.url.parameters["q"]).isEqualTo("bisiklet")
        assertThat(request.url.parameters["category"]).isEqualTo("sports.bikes")
        assertThat(request.url.parameters["cursor"]).isEqualTo("c1")
        assertThat(request.url.parameters["limit"]).isEqualTo("20")
    }

    @Test
    fun `the public feed works signed out and sends no token`() = runTest {
        val mock = MockApi { respondJson(ListingPage.serializer(), ListingPage(emptyList(), null)) }
        mock.api.listings(ListingQuery(), null, 20)
        assertThat(mock.requests.single().headers[HttpHeaders.Authorization]).isNull()
    }

    @Test
    fun `an account call while signed out fails before anything is sent`() = runTest {
        val mock = MockApi { error("nothing should be sent") }
        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.favorites() } }
        assertThat(error.status).isEqualTo(401)
        assertThat(mock.requests).isEmpty()
    }

    @Test
    fun `server errors become ApiError with code, message and field errors`() = runTest {
        val mock = MockApi(InMemorySessionStore(session())) {
            respondJsonText(
                """{"code":"validation_failed","message":"Check the form","fields":[{"field":"title","rule":"TOO_SHORT"}]}""",
                HttpStatusCode.UnprocessableEntity,
            )
        }

        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.listing("x") } }

        assertThat(error.status).isEqualTo(422)
        assertThat(error.code).isEqualTo("validation_failed")
        assertThat(error.message).isEqualTo("Check the form")
        assertThat(error.fields).containsExactly(FieldError("title", FieldError.Rule.TOO_SHORT))
    }

    @Test
    fun `a body that is not our error format still gives a usable ApiError`() = runTest {
        val mock = MockApi { respond("<html>Bad gateway</html>", HttpStatusCode.BadGateway) }

        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.listing("x") } }

        assertThat(error.status).isEqualTo(502)
        assertThat(error.code).isEqualTo("http_502")
    }

    @Test
    fun `a 401 refreshes the token once and retries with the new one`() = runTest {
        val store = InMemorySessionStore(session())
        val mock = MockApi(store) { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/refresh" -> respondJson(AuthTokens.serializer(), refreshed("access-2"))

                else ->
                    if (request.headers[HttpHeaders.Authorization] == "Bearer access-1") {
                        respondJsonText(unauthorized, HttpStatusCode.Unauthorized)
                    } else {
                        respondJson(ListSerializer, emptyList())
                    }
            }
        }

        assertThat(mock.api.favorites()).isEmpty()

        assertThat(mock.requests.map { it.url.encodedPath }).containsExactly(
            "/api/v1/me/favorites",
            "/api/v1/auth/refresh",
            "/api/v1/me/favorites",
        ).inOrder()
        assertThat(mock.requests.last().headers[HttpHeaders.Authorization]).isEqualTo("Bearer access-2")
        assertThat(store.current()?.refreshToken).isEqualTo("refresh-next")
    }

    @Test
    fun `a rejected refresh signs the user out`() = runTest {
        val store = InMemorySessionStore(session())
        val mock = MockApi(store) { request ->
            if (request.url.encodedPath == "/api/v1/auth/refresh") {
                respondJsonText("""{"code":"session_revoked","message":"No"}""", HttpStatusCode.Unauthorized)
            } else {
                respondJsonText(unauthorized, HttpStatusCode.Unauthorized)
            }
        }

        assertThrows(ApiError::class.java) { runBlocking { mock.api.favorites() } }

        assertThat(store.current()).isNull()
    }

    @Test
    fun `a wrong password on login does not touch the session or try to refresh`() = runTest {
        val store = InMemorySessionStore()
        val mock = MockApi(store) { respondJsonText("""{"code":"invalid_credentials","message":"Wrong email or password"}""", HttpStatusCode.Unauthorized) }

        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.login(LoginRequest("a@b.c", "wrong-password")) } }

        assertThat(error.code).isEqualTo("invalid_credentials")
        assertThat(store.current()).isNull()
        assertThat(mock.requests).hasSize(1)
        assertThat(mock.requests.single().headers[HttpHeaders.Authorization]).isNull()
    }

    @Test
    fun `creating a listing sends the idempotency key`() = runTest {
        val mock = MockApi(InMemorySessionStore(session())) { respondJson(ListingDto.serializer(), listing("new"), HttpStatusCode.Created) }

        mock.api.createListing(CreateListingRequest("Masa lambası", "Az kullanıldı, temiz", 250_00, "home.lighting", ItemCondition.GOOD, "İzmir"), "draft-7")

        assertThat(mock.requests.single().headers["Idempotency-Key"]).isEqualTo("draft-7")
    }

    @Test
    fun `favorite uses PUT to add and DELETE to remove`() = runTest {
        val mock = MockApi(InMemorySessionStore(session())) { respond("", HttpStatusCode.NoContent) }

        mock.api.setFavorite("l-4", true)
        mock.api.setFavorite("l-4", false)

        assertThat(mock.requests.map { it.method.value to it.url.encodedPath })
            .containsExactly("PUT" to "/api/v1/favorites/l-4", "DELETE" to "/api/v1/favorites/l-4").inOrder()
    }

    private companion object {
        val ListSerializer = kotlinx.serialization.builtins.ListSerializer(ListingDto.serializer())
    }
}
