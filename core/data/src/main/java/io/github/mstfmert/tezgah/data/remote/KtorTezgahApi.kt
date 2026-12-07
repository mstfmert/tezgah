package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.AppConfigDto
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.DeleteAccountRequest
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.PhoneCodeCheck
import io.github.mstfmert.tezgah.shared.PhoneCodeRequest
import io.github.mstfmert.tezgah.shared.PhoneCodeSent
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.PriceHintDto
import io.github.mstfmert.tezgah.shared.ReadRequest
import io.github.mstfmert.tezgah.shared.RefreshRequest
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.ReportRequest
import io.github.mstfmert.tezgah.shared.RespondOfferRequest
import io.github.mstfmert.tezgah.shared.SaveSearchRequest
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.SendOfferRequest
import io.github.mstfmert.tezgah.shared.SessionDto
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import io.github.mstfmert.tezgah.shared.UserDto
import io.github.mstfmert.tezgah.shared.WsTicketDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlin.math.min

class KtorTezgahApi(
    private val client: HttpClient,
    private val baseUrl: String,
    private val tokens: () -> TokenManager,
    private val reconnectDelayMs: Long = 1_000,
) : TezgahApi {

    private fun url(path: String) = baseUrl.trimEnd('/') + "/api/v1" + path

    // ---------- Public ----------

    override suspend fun config(): AppConfigDto = public { client.get(url("/config")) }

    override suspend fun catalog(etag: String?): CatalogResponse {
        val response = client.get(url("/catalog")) { etag?.let { header(HttpHeaders.IfNoneMatch, it) } }
        if (response.status == HttpStatusCode.NotModified) return CatalogResponse(null, etag)
        return CatalogResponse(check(response).body<CatalogDto>(), response.headers[HttpHeaders.ETag])
    }

    // ---------- Auth ----------

    override suspend fun register(request: RegisterRequest): AuthResponse =
        public { client.post(url("/auth/register")) { json(request) } }

    override suspend fun login(request: LoginRequest): AuthResponse =
        public { client.post(url("/auth/login")) { json(request) } }

    override suspend fun refresh(refreshToken: String): AuthTokens =
        public { client.post(url("/auth/refresh")) { json(RefreshRequest(refreshToken)) } }

    override suspend fun logout() = authedUnit { client.post(url("/auth/logout")) { bearer(it) } }

    override suspend fun logoutAll() = authedUnit { client.post(url("/auth/logout-all")) { bearer(it) } }

    // ---------- Account ----------

    override suspend fun me(): MeDto = authed { client.get(url("/me")) { bearer(it) } }

    override suspend fun updateMe(request: UpdateMeRequest): MeDto =
        authed {
            client.patch(url("/me")) {
                bearer(it)
                json(request)
            }
        }

    override suspend fun deleteAccount(password: String) =
        authedUnit {
            client.delete(url("/me")) {
                bearer(it)
                json(DeleteAccountRequest(password))
            }
        }

    override suspend fun exportData(): String =
        check(withAuth { client.post(url("/me/export")) { bearer(it) } }).bodyAsText()

    override suspend fun sessions(): List<SessionDto> = authed { client.get(url("/me/sessions")) { bearer(it) } }

    override suspend fun revokeSession(id: String) = authedUnit { client.delete(url("/me/sessions/${seg(id)}")) { bearer(it) } }

    // ---------- Listings ----------

    override suspend fun listings(query: ListingQuery, cursor: String?, limit: Int): ListingPage = optionalAuth {
        client.get(url("/listings")) {
            bearer(it)
            query.toParameters().forEach { (k, v) -> parameter(k, v) }
            cursor?.let { c -> parameter("cursor", c) }
            parameter("limit", limit)
        }
    }

    override suspend fun listing(id: String): ListingDto = optionalAuth { client.get(url("/listings/${seg(id)}")) { bearer(it) } }

    override suspend fun createListing(request: CreateListingRequest, idempotencyKey: String): ListingDto = authed {
        client.post(url("/listings")) {
            bearer(it)
            header("Idempotency-Key", idempotencyKey)
            json(request)
        }
    }

    override suspend fun updateListing(id: String, request: UpdateListingRequest): ListingDto =
        authed {
            client.patch(url("/listings/${seg(id)}")) {
                bearer(it)
                json(request)
            }
        }

    override suspend fun deleteListing(id: String) = authedUnit { client.delete(url("/listings/${seg(id)}")) { bearer(it) } }

    override suspend fun uploadPhoto(listingId: String, bytes: ByteArray, mimeType: String): PhotoDto = authed { token ->
        client.submitFormWithBinaryData(
            url = url("/listings/${seg(listingId)}/photos"),
            formData = formData {
                append(
                    "photo",
                    bytes,
                    Headers.build {
                        append(HttpHeaders.ContentType, mimeType)
                        append(HttpHeaders.ContentDisposition, "filename=\"photo\"")
                    },
                )
            },
        ) { bearer(token) }
    }

    override suspend fun myListings(): List<ListingDto> = authed { client.get(url("/me/listings")) { bearer(it) } }

    override suspend fun user(id: String): UserDto = public { client.get(url("/users/${seg(id)}")) }

    override suspend fun userListings(id: String): List<ListingDto> =
        optionalAuth { client.get(url("/users/${seg(id)}/listings")) { bearer(it) } }

    override suspend fun priceHint(categoryId: String): PriceHintDto =
        public { client.get(url("/price-hint")) { parameter("category", categoryId) } }

    override suspend fun favorites(): List<ListingDto> = authed { client.get(url("/me/favorites")) { bearer(it) } }

    override suspend fun setFavorite(listingId: String, favorite: Boolean) = authedUnit {
        val path = url("/favorites/${seg(listingId)}")
        if (favorite) client.put(path) { bearer(it) } else client.delete(path) { bearer(it) }
    }

    // ---------- Chat ----------

    override suspend fun conversations(): List<ConversationDto> = authed { client.get(url("/conversations")) { bearer(it) } }

    override suspend fun conversation(id: String): ConversationDto =
        authed { client.get(url("/conversations/${seg(id)}")) { bearer(it) } }

    override suspend fun startConversation(listingId: String): ConversationDto =
        authed {
            client.post(url("/conversations")) {
                bearer(it)
                json(StartConversationRequest(listingId))
            }
        }

    override suspend fun messages(conversationId: String, afterSeq: Long?, beforeSeq: Long?, limit: Int): List<MessageDto> = authed {
        client.get(url("/conversations/${seg(conversationId)}/messages")) {
            bearer(it)
            afterSeq?.let { s -> parameter("afterSeq", s) }
            beforeSeq?.let { s -> parameter("beforeSeq", s) }
            parameter("limit", limit)
        }
    }

    override suspend fun sendMessage(conversationId: String, text: String, clientMessageId: String): MessageDto = authed {
        client.post(url("/conversations/${seg(conversationId)}/messages")) {
            bearer(it)
            json(SendMessageRequest(text, clientMessageId))
        }
    }

    override suspend fun markRead(conversationId: String, upToSeq: Long) =
        authedUnit {
            client.post(url("/conversations/${seg(conversationId)}/read")) {
                bearer(it)
                json(ReadRequest(upToSeq))
            }
        }

    override suspend fun sendOffer(conversationId: String, amountKurus: Long, clientMessageId: String): MessageDto = authed {
        client.post(url("/conversations/${seg(conversationId)}/offers")) {
            bearer(it)
            json(SendOfferRequest(amountKurus, clientMessageId))
        }
    }

    override suspend fun respondOffer(conversationId: String, offerId: String, accept: Boolean): MessageDto = authed {
        client.post(url("/conversations/${seg(conversationId)}/offers/${seg(offerId)}/respond")) {
            bearer(it)
            json(RespondOfferRequest(accept))
        }
    }

    override suspend fun savedSearches(): List<SavedSearchDto> = authed { client.get(url("/me/saved-searches")) { bearer(it) } }

    override suspend fun saveSearch(parameters: Map<String, String>): SavedSearchDto =
        authed {
            client.post(url("/me/saved-searches")) {
                bearer(it)
                json(SaveSearchRequest(parameters))
            }
        }

    override suspend fun markSavedSearchSeen(id: String) =
        authedUnit { client.post(url("/me/saved-searches/${seg(id)}/seen")) { bearer(it) } }

    override suspend fun deleteSavedSearch(id: String) =
        authedUnit { client.delete(url("/me/saved-searches/${seg(id)}")) { bearer(it) } }

    override suspend fun requestPhoneCode(phone: String): PhoneCodeSent =
        authed {
            client.post(url("/me/phone/code")) {
                bearer(it)
                json(PhoneCodeRequest(phone))
            }
        }

    override suspend fun confirmPhone(phone: String, code: String): MeDto =
        authed {
            client.post(url("/me/phone")) {
                bearer(it)
                json(PhoneCodeCheck(phone, code))
            }
        }

    override suspend fun removePhone(): MeDto = authed { client.delete(url("/me/phone")) { bearer(it) } }

    override suspend fun requestLoginCode(phone: String): PhoneCodeSent =
        public { client.post(url("/auth/phone/code")) { json(PhoneCodeRequest(phone)) } }

    override suspend fun phoneLogin(phone: String, code: String): AuthResponse =
        public { client.post(url("/auth/phone/login")) { json(PhoneCodeCheck(phone, code)) } }

    override fun chatEvents(): Flow<ChatEvent> = channelFlow {
        var attempt = 0
        while (true) {
            try {
                // A fresh one-time ticket per connection: the access token itself never goes in a URL.
                val ticket = authed<WsTicketDto> { client.post(url("/ws-ticket")) { bearer(it) } }
                val wsUrl = url("/ws").replaceFirst("http", "ws") + "?ticket=" + ticket.ticket.encodeURLParameter()
                client.webSocket(wsUrl) {
                    attempt = 0
                    for (frame in incoming) {
                        if (frame is Frame.Text) {
                            runCatching { TezgahJson.decodeFromString(ChatEvent.serializer(), frame.readText()) }
                                .onSuccess { send(it) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                if (e.status == 401) return@channelFlow // signed out: the repository restarts on the next sign-in
            } catch (_: Exception) {
                // Network drop or server restart: fall through to the backoff below.
            }
            attempt++
            delay(min(reconnectDelayMs shl min(attempt, 5), 30_000))
        }
    }

    // ---------- Trust and safety ----------

    override suspend fun report(request: ReportRequest) = authedUnit {
        client.post(url("/reports")) {
            bearer(it)
            json(request)
        }
    }

    override suspend fun block(userId: String) = authedUnit { client.put(url("/blocks/${seg(userId)}")) { bearer(it) } }

    override suspend fun unblock(userId: String) = authedUnit { client.delete(url("/blocks/${seg(userId)}")) { bearer(it) } }

    override suspend fun blockedUsers(): List<UserDto> = authed { client.get(url("/me/blocks")) { bearer(it) } }

    // ---------- Plumbing ----------

    private fun seg(id: String) = id.encodeURLParameter()

    private fun HttpRequestBuilder.bearer(token: String?) {
        token?.let { bearerAuth(it) }
    }

    private inline fun <reified T> HttpRequestBuilder.json(body: T) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    /**
     * Runs a request with the current access token; on 401 refreshes once and retries. A request
     * without a session fails with 401 before it is sent.
     */
    private suspend fun withAuth(block: suspend (String) -> HttpResponse): HttpResponse {
        val manager = tokens()
        val token = manager.accessToken() ?: throw ApiError(401, "unauthorized", "Not signed in")
        val response = block(token)
        if (response.status != HttpStatusCode.Unauthorized) return response
        val fresh = manager.refresh(token) ?: return response
        return block(fresh)
    }

    /** Sends the token when signed in (for favorites in the feed), but works without one. */
    private suspend inline fun <reified T> optionalAuth(noinline block: suspend (String?) -> HttpResponse): T {
        val manager = tokens()
        val token = manager.accessToken()
        var response = block(token)
        if (token != null && response.status == HttpStatusCode.Unauthorized) {
            response = block(manager.refresh(token))
        }
        return check(response).body()
    }

    private suspend inline fun <reified T> authed(noinline block: suspend (String) -> HttpResponse): T = check(withAuth(block)).body()

    private suspend fun authedUnit(block: suspend (String) -> HttpResponse) {
        check(withAuth(block))
    }

    private suspend inline fun <reified T> public(block: () -> HttpResponse): T = check(block()).body()

    private suspend fun check(response: HttpResponse): HttpResponse {
        if (response.status.isSuccess()) return response
        val error = runCatching { TezgahJson.decodeFromString(ErrorResponse.serializer(), response.bodyAsText()) }.getOrNull()
        throw ApiError(
            status = response.status.value,
            code = error?.code ?: "http_${response.status.value}",
            message = error?.message ?: response.status.description,
            fields = error?.fields.orEmpty(),
        )
    }
}
