package io.github.mstfmert.tezgah.data.remote

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.MockApi
import io.github.mstfmert.tezgah.NOW
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.refreshed
import io.github.mstfmert.tezgah.respondEmpty
import io.github.mstfmert.tezgah.respondJson
import io.github.mstfmert.tezgah.respondJsonText
import io.github.mstfmert.tezgah.respondText
import io.github.mstfmert.tezgah.session
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.DefaultCatalog
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.IntegrityRequest
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.PhoneCodeSent
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test

class RetrofitTezgahApiTest {
    private val unauthorized = """{"code":"session_expired","message":"Sign in again"}"""
    private val servers = mutableListOf<MockApi>()

    private fun mock(store: SessionStore = InMemorySessionStore(), handler: (RecordedRequest) -> MockResponse) =
        MockApi(store, handler = handler).also { servers += it }

    @After
    fun closeServers() = servers.forEach { it.close() }

    @Test
    fun `sends the access token and the query as parameters under api v1`() = runTest {
        val mock = mock(InMemorySessionStore(session())) { respondJson(ListingPage.serializer(), ListingPage(listOf(listing("a")), "c2")) }

        val page = mock.api.listings(
            ListingQuery(text = "bisiklet", categoryId = "sports.bikes", sort = SortOrder.PRICE_ASC, attributes = mapOf("wheel_size" to "26\"")),
            cursor = "c1",
            limit = 20,
        )

        assertThat(page.items.single().id).isEqualTo("a")
        assertThat(page.nextCursor).isEqualTo("c2")
        val request = mock.requests.single()
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer access-1")
        assertThat(request.headers["X-Device-Name"]).isEqualTo("Android")
        assertThat(request.url.encodedPath).isEqualTo("/api/v1/listings")
        assertThat(request.url.queryParameter("q")).isEqualTo("bisiklet")
        assertThat(request.url.queryParameter("category")).isEqualTo("sports.bikes")
        assertThat(request.url.queryParameter("a.wheel_size")).isEqualTo("26\"")
        assertThat(request.url.queryParameter("cursor")).isEqualTo("c1")
        assertThat(request.url.queryParameter("limit")).isEqualTo("20")
    }

    @Test
    fun `the public feed works signed out and sends no token`() = runTest {
        val mock = mock { respondJson(ListingPage.serializer(), ListingPage(emptyList(), null)) }
        mock.api.listings(ListingQuery(), null, 20)
        assertThat(mock.requests.single().headers["Authorization"]).isNull()
    }

    @Test
    fun `an account call while signed out fails before anything is sent`() = runTest {
        val mock = mock { error("nothing should be sent") }
        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.favorites() } }
        assertThat(error.status).isEqualTo(401)
        assertThat(mock.requests).isEmpty()
    }

    @Test
    fun `server errors become ApiError with code, message and field errors`() = runTest {
        val mock = mock(InMemorySessionStore(session())) {
            respondJsonText("""{"code":"validation_failed","message":"Check the form","fields":[{"field":"title","rule":"TOO_SHORT"}]}""", 422)
        }

        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.listing("x") } }

        assertThat(error.status).isEqualTo(422)
        assertThat(error.code).isEqualTo("validation_failed")
        assertThat(error.message).isEqualTo("Check the form")
        assertThat(error.fields).containsExactly(FieldError("title", FieldError.Rule.TOO_SHORT))
    }

    @Test
    fun `a body that is not our error format still gives a usable ApiError`() = runTest {
        val mock = mock { respondText("<html>Bad gateway</html>", 502) }

        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.listing("x") } }

        assertThat(error.status).isEqualTo(502)
        assertThat(error.code).isEqualTo("http_502")
    }

    @Test
    fun `a 401 refreshes the token once and retries with the new one`() = runTest {
        val store = InMemorySessionStore(session())
        val mock = mock(store) { request ->
            when {
                request.url.encodedPath == "/api/v1/auth/refresh" -> respondJson(AuthTokens.serializer(), refreshed("access-2"))
                request.headers["Authorization"] == "Bearer access-1" -> respondJsonText(unauthorized, 401)
                else -> respondJson(ListSerializer, emptyList())
            }
        }

        assertThat(mock.api.favorites()).isEmpty()

        assertThat(mock.requests.map { it.url.encodedPath }).containsExactly(
            "/api/v1/me/favorites",
            "/api/v1/auth/refresh",
            "/api/v1/me/favorites",
        ).inOrder()
        assertThat(mock.requests.last().headers["Authorization"]).isEqualTo("Bearer access-2")
        assertThat(mock.requests[1].headers["Authorization"]).isNull()
        assertThat(store.current()?.refreshToken).isEqualTo("refresh-next")
    }

    @Test
    fun `many parallel calls with an expired token share one refresh and all finish`() = runBlocking {
        // More calls than OkHttp's 5 per-host slots, all waiting for the same refresh.
        val store = InMemorySessionStore(session(expiresAt = NOW - 1))
        val mock = mock(store) { request ->
            when {
                request.url.encodedPath == "/api/v1/auth/refresh" -> respondJson(AuthTokens.serializer(), refreshed("access-2"))
                request.headers["Authorization"] == "Bearer access-2" -> respondJson(ListSerializer, emptyList())
                else -> respondJsonText(unauthorized, 401)
            }
        }

        val results = withTimeout(10_000) {
            (1..8).map { async(Dispatchers.IO) { mock.api.favorites() } }.awaitAll()
        }

        assertThat(results).hasSize(8)
        assertThat(mock.requests.count { it.url.encodedPath == "/api/v1/auth/refresh" }).isEqualTo(1)
    }

    @Test
    fun `a rejected refresh signs the user out`() = runTest {
        val store = InMemorySessionStore(session())
        val mock = mock(store) { request ->
            if (request.url.encodedPath == "/api/v1/auth/refresh") {
                respondJsonText("""{"code":"session_revoked","message":"No"}""", 401)
            } else {
                respondJsonText(unauthorized, 401)
            }
        }

        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.favorites() } }

        assertThat(error.status).isEqualTo(401)
        assertThat(store.current()).isNull()
    }

    @Test
    fun `the feed falls back to signed out when the session can't be refreshed`() = runTest {
        val store = InMemorySessionStore(session())
        val mock = mock(store) { request ->
            when {
                request.url.encodedPath == "/api/v1/auth/refresh" -> respondJsonText("""{"code":"session_revoked","message":"No"}""", 401)
                request.headers["Authorization"] != null -> respondJsonText(unauthorized, 401)
                else -> respondJson(ListingPage.serializer(), ListingPage(listOf(listing("a")), null))
            }
        }

        val page = mock.api.listings(ListingQuery(), null, 20)

        assertThat(page.items.single().id).isEqualTo("a")
        assertThat(mock.requests.last().headers["Authorization"]).isNull()
    }

    @Test
    fun `a wrong password on login does not touch the session or try to refresh`() = runTest {
        val store = InMemorySessionStore()
        val mock = mock(store) { respondJsonText("""{"code":"invalid_credentials","message":"Wrong email or password"}""", 401) }

        val error = assertThrows(ApiError::class.java) { runBlocking { mock.api.login(LoginRequest("a@b.c", "wrong-password")) } }

        assertThat(error.code).isEqualTo("invalid_credentials")
        assertThat(store.current()).isNull()
        assertThat(mock.requests).hasSize(1)
        assertThat(mock.requests.single().headers["Authorization"]).isNull()
    }

    @Test
    fun `creating a listing sends the idempotency key`() = runTest {
        val mock = mock(InMemorySessionStore(session())) { respondJson(ListingDto.serializer(), listing("new"), 201) }

        mock.api.createListing(CreateListingRequest("Masa lambası", "Az kullanıldı, temiz", 250_00, "home.lighting", ItemCondition.GOOD, "İzmir"), "draft-7")

        assertThat(mock.requests.single().headers["Idempotency-Key"]).isEqualTo("draft-7")
    }

    @Test
    fun `SMS code requests carry an integrity token bound to the number`() = runTest {
        val asked = mutableListOf<String>()
        val mock = MockApi(
            InMemorySessionStore(session()),
            integrity = { hash ->
                asked += hash
                "token-for-$hash"
            },
        ) { respondJson(PhoneCodeSent.serializer(), PhoneCodeSent(NOW, NOW)) }.also { servers += it }

        mock.api.requestLoginCode("0532 123 45 67")
        mock.api.requestPhoneCode("+905321234567")

        // Both spellings are the same number, so the server sees the same hash for both.
        assertThat(asked.toSet()).containsExactly(IntegrityRequest.phoneCode("05321234567"))
        assertThat(mock.requests.map { it.headers[IntegrityRequest.HEADER] }).containsExactly("token-for-${asked[0]}", "token-for-${asked[1]}")
    }

    @Test
    fun `without an integrity token the header is left out`() = runTest {
        val mock = mock { respondJson(PhoneCodeSent.serializer(), PhoneCodeSent(NOW, NOW)) }

        mock.api.requestLoginCode("05321234567")

        assertThat(mock.requests.single().headers[IntegrityRequest.HEADER]).isNull()
    }

    @Test
    fun `the push token is registered with PUT and removed with DELETE`() = runTest {
        val mock = mock(InMemorySessionStore(session())) { respondEmpty() }

        mock.api.registerPushToken("fcm-token-1")
        mock.api.unregisterPushToken()

        assertThat(mock.requests.map { it.method to it.url.encodedPath })
            .containsExactly("PUT" to "/api/v1/me/push-token", "DELETE" to "/api/v1/me/push-token").inOrder()
        assertThat(mock.requests.first().body?.utf8()).isEqualTo("""{"token":"fcm-token-1"}""")
    }

    @Test
    fun `favorite uses PUT to add and DELETE to remove`() = runTest {
        val mock = mock(InMemorySessionStore(session())) { respondEmpty() }

        mock.api.setFavorite("l-4", true)
        mock.api.setFavorite("l-4", false)

        assertThat(mock.requests.map { it.method to it.url.encodedPath })
            .containsExactly("PUT" to "/api/v1/favorites/l-4", "DELETE" to "/api/v1/favorites/l-4").inOrder()
    }

    @Test
    fun `path segments are encoded`() = runTest {
        val mock = mock { respondJson(ListingDto.serializer(), listing("a b")) }

        mock.api.listing("a b/../c")

        assertThat(mock.requests.single().url.encodedPath).isEqualTo("/api/v1/listings/a%20b%2F..%2Fc")
    }

    @Test
    fun `the catalog is only downloaded when its ETag changed`() = runTest {
        val mock = mock { request ->
            if (request.headers["If-None-Match"] == "\"v1\"") {
                respondEmpty(304)
            } else {
                respondJson(io.github.mstfmert.tezgah.shared.CatalogDto.serializer(), DefaultCatalog.catalog)
                    .newBuilder().setHeader("ETag", "\"v1\"").build()
            }
        }

        val first = mock.api.catalog(etag = null)
        val second = mock.api.catalog(etag = first.etag)

        assertThat(first.catalog?.categories).isNotEmpty()
        assertThat(first.etag).isEqualTo("\"v1\"")
        assertThat(second.catalog).isNull()
        assertThat(second.etag).isEqualTo("\"v1\"")
    }

    @Test
    fun `a photo is uploaded as multipart with its content type`() = runTest {
        val mock = mock(InMemorySessionStore(session())) { respondJson(PhotoDto.serializer(), PhotoDto("/p.jpg", "/p-t.jpg", 10, 10), 201) }

        mock.api.uploadPhoto("l-1", byteArrayOf(1, 2, 3), "image/jpeg")

        val request = mock.requests.single()
        assertThat(request.url.encodedPath).isEqualTo("/api/v1/listings/l-1/photos")
        assertThat(request.headers["Content-Type"]).startsWith("multipart/form-data")
        val body = request.body?.utf8().orEmpty()
        assertThat(body).contains("""name="photo"""")
        assertThat(body).contains("Content-Type: image/jpeg")
    }

    private companion object {
        val ListSerializer = kotlinx.serialization.builtins.ListSerializer(ListingDto.serializer())
    }
}
