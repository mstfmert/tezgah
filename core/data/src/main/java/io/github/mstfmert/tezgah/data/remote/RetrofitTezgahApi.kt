package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.AppConfigDto
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.DeleteAccountRequest
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.IntegrityRequest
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
import io.github.mstfmert.tezgah.shared.PushTokenRequest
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import retrofit2.Response
import java.io.IOException
import kotlin.math.min

/** [TezgahApi] over Retrofit for HTTP calls and an OkHttp WebSocket for chat events. */
class RetrofitTezgahApi(
    private val service: TezgahService,
    private val refreshService: TezgahService,
    private val client: OkHttpClient,
    private val baseUrl: String,
    private val reconnectDelayMs: Long = 1_000,
    private val integrity: IntegrityTokens = IntegrityTokens.None,
) : TezgahApi {

    // ---------- Public ----------

    override suspend fun config(): AppConfigDto = body { service.config() }

    override suspend fun catalog(etag: String?): CatalogResponse {
        val response = service.catalog(etag)
        if (response.code() == HTTP_NOT_MODIFIED) return CatalogResponse(null, etag)
        return CatalogResponse(body { response }, response.headers()["ETag"])
    }

    // ---------- Auth ----------

    override suspend fun register(request: RegisterRequest): AuthResponse = body { service.register(request) }

    override suspend fun login(request: LoginRequest): AuthResponse = body { service.login(request) }

    override suspend fun refresh(refreshToken: String): AuthTokens = body { refreshService.refresh(RefreshRequest(refreshToken)) }

    override suspend fun logout() = unit { service.logout() }

    override suspend fun logoutAll() = unit { service.logoutAll() }

    override suspend fun requestLoginCode(phone: String): PhoneCodeSent = body { service.requestLoginCode(PhoneCodeRequest(phone), integrityToken(phone)) }

    override suspend fun phoneLogin(phone: String, code: String): AuthResponse = body { service.phoneLogin(PhoneCodeCheck(phone, code)) }

    // ---------- Account ----------

    override suspend fun me(): MeDto = body { service.me() }

    override suspend fun updateMe(request: UpdateMeRequest): MeDto = body { service.updateMe(request) }

    override suspend fun deleteAccount(password: String) = unit { service.deleteAccount(DeleteAccountRequest(password)) }

    override suspend fun exportData(): String = body { service.exportData() }.string()

    override suspend fun sessions(): List<SessionDto> = body { service.sessions() }

    override suspend fun revokeSession(id: String) = unit { service.revokeSession(id) }

    override suspend fun requestPhoneCode(phone: String): PhoneCodeSent = body { service.requestPhoneCode(PhoneCodeRequest(phone), integrityToken(phone)) }

    override suspend fun confirmPhone(phone: String, code: String): MeDto = body { service.confirmPhone(PhoneCodeCheck(phone, code)) }

    override suspend fun removePhone(): MeDto = body { service.removePhone() }

    // ---------- Listings ----------

    override suspend fun listings(query: ListingQuery, cursor: String?, limit: Int): ListingPage =
        body { service.listings(query.toParameters(), cursor, limit) }

    override suspend fun listing(id: String): ListingDto = body { service.listing(id) }

    override suspend fun createListing(request: CreateListingRequest, idempotencyKey: String): ListingDto =
        body { service.createListing(idempotencyKey, request) }

    override suspend fun updateListing(id: String, request: UpdateListingRequest): ListingDto = body { service.updateListing(id, request) }

    override suspend fun deleteListing(id: String) = unit { service.deleteListing(id) }

    override suspend fun uploadPhoto(listingId: String, bytes: ByteArray, mimeType: String): PhotoDto {
        val part = MultipartBody.Part.createFormData("photo", "photo", bytes.toRequestBody(mimeType.toMediaType()))
        return body { service.uploadPhoto(listingId, part) }
    }

    override suspend fun myListings(): List<ListingDto> = body { service.myListings() }

    override suspend fun user(id: String): UserDto = body { service.user(id) }

    override suspend fun userListings(id: String): List<ListingDto> = body { service.userListings(id) }

    override suspend fun priceHint(categoryId: String): PriceHintDto = body { service.priceHint(categoryId) }

    override suspend fun favorites(): List<ListingDto> = body { service.favorites() }

    override suspend fun setFavorite(listingId: String, favorite: Boolean) =
        unit { if (favorite) service.addFavorite(listingId) else service.removeFavorite(listingId) }

    override suspend fun savedSearches(): List<SavedSearchDto> = body { service.savedSearches() }

    override suspend fun saveSearch(parameters: Map<String, String>): SavedSearchDto = body { service.saveSearch(SaveSearchRequest(parameters)) }

    override suspend fun markSavedSearchSeen(id: String) = unit { service.markSavedSearchSeen(id) }

    override suspend fun deleteSavedSearch(id: String) = unit { service.deleteSavedSearch(id) }

    override suspend fun registerPushToken(token: String) = unit { service.registerPushToken(PushTokenRequest(token)) }

    override suspend fun unregisterPushToken() = unit { service.unregisterPushToken() }

    // ---------- Chat ----------

    override suspend fun conversations(): List<ConversationDto> = body { service.conversations() }

    override suspend fun conversation(id: String): ConversationDto = body { service.conversation(id) }

    override suspend fun startConversation(listingId: String): ConversationDto =
        body { service.startConversation(StartConversationRequest(listingId)) }

    override suspend fun messages(conversationId: String, afterSeq: Long?, beforeSeq: Long?, limit: Int): List<MessageDto> =
        body { service.messages(conversationId, afterSeq, beforeSeq, limit) }

    override suspend fun sendMessage(conversationId: String, text: String, clientMessageId: String): MessageDto =
        body { service.sendMessage(conversationId, SendMessageRequest(text, clientMessageId)) }

    override suspend fun markRead(conversationId: String, upToSeq: Long) = unit { service.markRead(conversationId, ReadRequest(upToSeq)) }

    override suspend fun sendOffer(conversationId: String, amountKurus: Long, clientMessageId: String): MessageDto =
        body { service.sendOffer(conversationId, SendOfferRequest(amountKurus, clientMessageId)) }

    override suspend fun respondOffer(conversationId: String, offerId: String, accept: Boolean): MessageDto =
        body { service.respondOffer(conversationId, offerId, RespondOfferRequest(accept)) }

    @Suppress("TooGenericExceptionCaught") // Any failure of one connection leads to a reconnect.
    override fun chatEvents(): Flow<ChatEvent> = channelFlow {
        var attempt = 0
        while (true) {
            try {
                // A fresh one-time ticket per connection: the access token itself never goes in a URL.
                val ticket = body { service.wsTicket() }.ticket
                socketEvents(ticket, onConnected = { attempt = 0 }).collect { send(it) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiError) {
                if (e.status == HTTP_UNAUTHORIZED) return@channelFlow // signed out: the repository restarts on the next sign-in
            } catch (_: Exception) {
                // Network drop or server restart: fall through to the backoff below.
            }
            attempt++
            delay(min(reconnectDelayMs shl min(attempt, MAX_BACKOFF_SHIFT), MAX_BACKOFF_MS))
        }
    }

    /** One WebSocket connection's events; completes when the server closes it, fails on a network error. */
    private fun socketEvents(ticket: String, onConnected: () -> Unit): Flow<ChatEvent> = callbackFlow {
        val url = baseUrl.toHttpUrl().newBuilder().addPathSegments("api/v1/ws").addQueryParameter("ticket", ticket).build()
        val socket = client.newWebSocket(
            Request.Builder().url(url).build(),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: okhttp3.Response) = onConnected()

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching { TezgahJson.decodeFromString(ChatEvent.serializer(), text) }.onSuccess { trySend(it) }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(code, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    channel.close()
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: okhttp3.Response?) {
                    channel.close(t as? IOException ?: IOException(t))
                }
            },
        )
        awaitClose { socket.cancel() }
    }

    // ---------- Trust and safety ----------

    override suspend fun report(request: ReportRequest) = unit { service.report(request) }

    override suspend fun block(userId: String) = unit { service.block(userId) }

    override suspend fun unblock(userId: String) = unit { service.unblock(userId) }

    override suspend fun blockedUsers(): List<UserDto> = body { service.blockedUsers() }

    // ---------- Plumbing ----------

    /** Sending an SMS costs money, so those calls carry proof that they come from the real app. */
    private suspend fun integrityToken(phone: String): String? = integrity.token(IntegrityRequest.phoneCode(phone))

    private suspend fun <T : Any> body(call: suspend () -> Response<T>): T {
        val response = successful(call())
        return checkNotNull(response.body()) { "Empty body from ${response.raw().request.url.encodedPath}" }
    }

    private suspend fun unit(call: suspend () -> Response<*>) {
        successful(call())
    }

    private fun <T> successful(response: Response<T>): Response<T> {
        if (response.isSuccessful) return response
        val code = response.code()
        val error = runCatching { TezgahJson.decodeFromString(ErrorResponse.serializer(), response.errorBody()?.string().orEmpty()) }.getOrNull()
        throw ApiError(
            status = code,
            code = error?.code ?: "http_$code",
            message = error?.message ?: response.message().ifBlank { "HTTP $code" },
            fields = error?.fields.orEmpty(),
        )
    }

    private companion object {
        const val HTTP_NOT_MODIFIED = 304
        const val HTTP_UNAUTHORIZED = 401
        const val MAX_BACKOFF_SHIFT = 5
        const val MAX_BACKOFF_MS = 30_000L
    }
}
