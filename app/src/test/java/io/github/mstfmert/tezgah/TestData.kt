package io.github.mstfmert.tezgah

import io.github.mstfmert.tezgah.data.remote.HttpClientFactory
import io.github.mstfmert.tezgah.data.remote.KtorTezgahApi
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.data.work.PhotoUploadScheduler
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.TezgahJson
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

fun listing(id: Long, title: String = "Listing $id", favorite: Boolean = false) = ListingDto(
    id = id,
    sellerId = 1,
    sellerName = "Seller",
    title = title,
    description = "A description long enough",
    priceKurus = 100_00,
    category = Category.OTHER,
    condition = ItemCondition.GOOD,
    city = "İstanbul",
    status = ListingStatus.ACTIVE,
    photoUrls = listOf("/images/$id.jpg"),
    createdAt = 1_700_000_000_000 + id,
    isFavorite = favorite,
)

fun <T> MockRequestHandleScope.respondJson(serializer: KSerializer<T>, value: T, status: HttpStatusCode = HttpStatusCode.OK) =
    respondJsonText(TezgahJson.encodeToString(serializer, value), status)

fun MockRequestHandleScope.respondJsonText(json: String, status: HttpStatusCode = HttpStatusCode.OK) =
    respond(json, status, headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()))

/** A real [KtorTezgahApi] wired to a mock engine, plus every request it made. */
class MockApi(
    session: SessionStore,
    handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
) {
    val requests = mutableListOf<HttpRequestData>()
    private val engine = MockEngine { request ->
        requests += request
        handler(request)
    }
    val api = KtorTezgahApi(HttpClientFactory.create(engine, session), "http://test", session)
}

class FakeUploads : PhotoUploadScheduler {
    val scheduled = mutableListOf<Pair<Long, List<File>>>()
    val pending = MutableStateFlow<Set<Long>>(emptySet())

    override fun schedule(listingId: Long, photos: List<File>) {
        scheduled += listingId to photos
        pending.value = pending.value + listingId
    }

    override fun pendingListingIds(): Flow<Set<Long>> = pending
}
