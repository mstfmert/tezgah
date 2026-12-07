package io.github.mstfmert.tezgah

import io.github.mstfmert.tezgah.data.remote.HttpClientFactory
import io.github.mstfmert.tezgah.data.remote.KtorTezgahApi
import io.github.mstfmert.tezgah.data.remote.TokenManager
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.data.session.Session
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.data.work.PhotoUploadScheduler
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.github.mstfmert.tezgah.shared.UserDto
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.KSerializer
import java.io.File

/** A clock far from token expiry; tests that care about expiry pass their own. */
const val NOW = 1_700_000_000_000L

fun session(accessToken: String = "access-1", expiresAt: Long = NOW + 15 * 60_000) =
    Session(userId = "u-1", displayName = "Ayşe", accessToken = accessToken, refreshToken = "refresh-1", accessExpiresAt = expiresAt)

fun listing(id: String, title: String = "Listing $id", favorite: Boolean = false) = ListingDto(
    id = id,
    seller = UserDto("u-2", "Seller", memberSince = NOW),
    title = title,
    description = "A description long enough",
    priceKurus = 100_00,
    negotiable = true,
    categoryId = "home.lighting",
    condition = ItemCondition.GOOD,
    city = "İstanbul",
    district = "Kadıköy",
    status = ListingStatus.ACTIVE,
    photos = listOf(PhotoDto("/images/$id.jpg", "/images/$id-t.jpg", 800, 1000)),
    createdAt = NOW,
    updatedAt = NOW,
    isFavorite = favorite,
)

fun <T> MockRequestHandleScope.respondJson(serializer: KSerializer<T>, value: T, status: HttpStatusCode = HttpStatusCode.OK) =
    respondJsonText(TezgahJson.encodeToString(serializer, value), status)

fun MockRequestHandleScope.respondJsonText(json: String, status: HttpStatusCode = HttpStatusCode.OK) =
    respond(json, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))

/**
 * A real [KtorTezgahApi] and [TokenManager] wired to a mock engine, plus every request made.
 * Refreshes go through the same engine, so a test can answer `/auth/refresh` like the server.
 */
class MockApi(
    val store: SessionStore = InMemorySessionStore(),
    now: () -> Long = { NOW },
    handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
) {
    val requests = mutableListOf<HttpRequestData>()
    private val engine = MockEngine { request ->
        requests += request
        handler(request)
    }
    lateinit var tokens: TokenManager
        private set
    val api = KtorTezgahApi(HttpClientFactory.create(engine), "http://test", tokens = { tokens }, reconnectDelayMs = 1)

    init {
        tokens = TokenManager(store, refresher = { api.refresh(it) }, now = now)
    }
}

fun refreshed(access: String) = AuthTokens(access, "refresh-next", NOW + 15 * 60_000)

class FakeUploads : PhotoUploadScheduler {
    val scheduled = mutableListOf<Pair<String, List<File>>>()
    val pending = MutableStateFlow<Set<String>>(emptySet())

    override fun schedule(listingId: String, photos: List<File>) {
        scheduled += listingId to photos
        pending.value = pending.value + listingId
    }

    override fun pendingListingIds(): Flow<Set<String>> = pending
}
