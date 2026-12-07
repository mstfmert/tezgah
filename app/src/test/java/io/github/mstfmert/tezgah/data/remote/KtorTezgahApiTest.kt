package io.github.mstfmert.tezgah.data.remote

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.MockApi
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.data.session.Session
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.respondJson
import io.github.mstfmert.tezgah.respondJsonText
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.SortOrder
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertThrows
import org.junit.Test

class KtorTezgahApiTest {
    private val signedIn = Session(token = "tok-123", userId = 7, displayName = "Ayşe")

    @Test
    fun `sends the session token and the query as parameters`() = runTest {
        val session = InMemorySessionStore(signedIn)
        val mock = MockApi(session) { respondJson(ListingPage.serializer(), ListingPage(listOf(listing(1)), "5_1")) }

        val page = mock.api.listings(ListingQuery(text = "bisiklet", category = Category.VEHICLES, sort = SortOrder.PRICE_ASC), cursor = "9_2", limit = 20)

        assertThat(page.items.single().id).isEqualTo(1)
        assertThat(page.nextCursor).isEqualTo("5_1")
        val request = mock.requests.single()
        assertThat(request.headers[HttpHeaders.Authorization]).isEqualTo("Bearer tok-123")
        assertThat(request.url.encodedPath).isEqualTo("/api/listings")
        assertThat(request.url.parameters["q"]).isEqualTo("bisiklet")
        assertThat(request.url.parameters["category"]).isEqualTo("VEHICLES")
        assertThat(request.url.parameters["cursor"]).isEqualTo("9_2")
        assertThat(request.url.parameters["limit"]).isEqualTo("20")
    }

    @Test
    fun `no token is sent when signed out`() = runTest {
        val mock = MockApi(InMemorySessionStore()) { respondJson(ListingPage.serializer(), ListingPage(emptyList(), null)) }
        mock.api.listings(ListingQuery(), null, 20)
        assertThat(mock.requests.single().headers[HttpHeaders.Authorization]).isNull()
    }

    @Test
    fun `server errors become ApiError with code, message and field errors`() = runTest {
        val mock = MockApi(InMemorySessionStore(signedIn)) {
            respondJsonText(
                """{"code":"validation","message":"Check the form","fields":[{"field":"title","rule":"TOO_SHORT"}]}""",
                HttpStatusCode.BadRequest,
            )
        }

        val error = assertThrows(ApiError::class.java) { kotlinx.coroutines.runBlocking { mock.api.listing(3) } }

        assertThat(error.status).isEqualTo(400)
        assertThat(error.code).isEqualTo("validation")
        assertThat(error.message).isEqualTo("Check the form")
        assertThat(error.fields).containsExactly(FieldError("title", FieldError.Rule.TOO_SHORT))
    }

    @Test
    fun `a body that is not our error format still gives a usable ApiError`() = runTest {
        val mock = MockApi(InMemorySessionStore()) { respond("<html>Bad gateway</html>", HttpStatusCode.BadGateway) }

        val error = assertThrows(ApiError::class.java) { kotlinx.coroutines.runBlocking { mock.api.listing(3) } }

        assertThat(error.status).isEqualTo(502)
        assertThat(error.code).isEqualTo("http_502")
    }

    @Test
    fun `401 on an authenticated call signs the user out`() = runTest {
        val session = InMemorySessionStore(signedIn)
        val mock = MockApi(session) { respondJsonText("""{"code":"unauthorized","message":"Sign in again"}""", HttpStatusCode.Unauthorized) }

        assertThrows(ApiError::class.java) { kotlinx.coroutines.runBlocking { mock.api.favorites() } }

        assertThat(session.current()).isNull()
    }

    @Test
    fun `401 from a wrong password does not touch the session`() = runTest {
        // Signed out: the login call carries no token, so its 401 means "wrong credentials", not "expired".
        val session = InMemorySessionStore()
        val mock = MockApi(session) { respondJsonText("""{"code":"invalid_credentials","message":"Wrong email or password"}""", HttpStatusCode.Unauthorized) }

        val error = assertThrows(ApiError::class.java) {
            kotlinx.coroutines.runBlocking { mock.api.login(LoginRequest("a@b.c", "wrong-password")) }
        }

        assertThat(error.code).isEqualTo("invalid_credentials")
        assertThat(session.current()).isNull()
        assertThat(mock.requests.single().headers[HttpHeaders.Authorization]).isNull()
    }

    @Test
    fun `favorite uses PUT to add and DELETE to remove`() = runTest {
        val mock = MockApi(InMemorySessionStore(signedIn)) { respond("", HttpStatusCode.NoContent) }

        mock.api.setFavorite(4, true)
        mock.api.setFavorite(4, false)

        assertThat(mock.requests.map { it.method.value to it.url.encodedPath })
            .containsExactly("PUT" to "/api/favorites/4", "DELETE" to "/api/favorites/4").inOrder()
    }
}
