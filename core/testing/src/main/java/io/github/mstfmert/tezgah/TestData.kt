package io.github.mstfmert.tezgah

import io.github.mstfmert.tezgah.data.remote.HttpClientFactory
import io.github.mstfmert.tezgah.data.remote.IntegrityTokens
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.KSerializer
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import java.io.Closeable
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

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

fun <T> respondJson(serializer: KSerializer<T>, value: T, status: Int = 200): MockResponse =
    respondJsonText(TezgahJson.encodeToString(serializer, value), status)

fun respondJsonText(json: String, status: Int = 200): MockResponse =
    MockResponse.Builder().code(status).setHeader("Content-Type", "application/json").body(json).build()

fun respondText(text: String, status: Int): MockResponse = MockResponse.Builder().code(status).body(text).build()

fun respondEmpty(status: Int = 204): MockResponse = MockResponse.Builder().code(status).build()

/**
 * A real Retrofit [TezgahApi][io.github.mstfmert.tezgah.data.remote.TezgahApi], OkHttp client and
 * [TokenManager] talking to a local [MockWebServer], plus every request it received. Refreshes go
 * to the same server, so a test can answer `/auth/refresh` like the real one. Close it after the test.
 */
class MockApi(
    val store: SessionStore = InMemorySessionStore(),
    now: () -> Long = { NOW },
    integrity: IntegrityTokens = IntegrityTokens.None,
    handler: (RecordedRequest) -> MockResponse,
) : Closeable {
    private val recorded = CopyOnWriteArrayList<RecordedRequest>()
    val requests: List<RecordedRequest> get() = recorded

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recorded += request
                return runCatching { handler(request) }.getOrElse { respondText(it.message.orEmpty(), 500) }
            }
        }
        start()
    }

    lateinit var tokens: TokenManager
        private set
    val api = HttpClientFactory.api(HttpClientFactory.okHttp(tokens = { tokens }), server.url("/").toString(), reconnectDelayMs = 1, integrity = integrity)

    init {
        tokens = TokenManager(store, refresher = { api.refresh(it) }, now = now)
    }

    override fun close() = server.close()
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
