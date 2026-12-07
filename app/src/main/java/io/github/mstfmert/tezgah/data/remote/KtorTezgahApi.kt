package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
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
import io.ktor.http.contentType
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
    private val session: SessionStore,
    private val reconnectDelayMs: Long = 1_000,
) : TezgahApi {

    private fun url(path: String) = baseUrl.trimEnd('/') + path

    override suspend fun register(request: RegisterRequest): AuthResponse =
        call { client.post(url("/api/auth/register")) { json(request) } }

    override suspend fun login(request: LoginRequest): AuthResponse =
        call { client.post(url("/api/auth/login")) { json(request) } }

    override suspend fun listings(query: ListingQuery, cursor: String?, limit: Int): ListingPage = call {
        client.get(url("/api/listings")) {
            query.toParameters().forEach { (k, v) -> parameter(k, v) }
            cursor?.let { parameter("cursor", it) }
            parameter("limit", limit)
        }
    }

    override suspend fun listing(id: Long): ListingDto = call { client.get(url("/api/listings/$id")) }

    override suspend fun createListing(request: CreateListingRequest): ListingDto =
        call { client.post(url("/api/listings")) { json(request) } }

    override suspend fun updateListing(id: Long, request: UpdateListingRequest): ListingDto =
        call { client.patch(url("/api/listings/$id")) { json(request) } }

    override suspend fun deleteListing(id: Long) = callUnit { client.delete(url("/api/listings/$id")) }

    override suspend fun uploadPhoto(listingId: Long, bytes: ByteArray, mimeType: String): ListingDto = call {
        client.submitFormWithBinaryData(
            url = url("/api/listings/$listingId/photos"),
            formData = formData {
                append("photo", bytes, Headers.build {
                    append(HttpHeaders.ContentType, mimeType)
                    append(HttpHeaders.ContentDisposition, "filename=\"photo\"")
                })
            },
        )
    }

    override suspend fun myListings(): List<ListingDto> = call { client.get(url("/api/me/listings")) }

    override suspend fun favorites(): List<ListingDto> = call { client.get(url("/api/me/favorites")) }

    override suspend fun setFavorite(listingId: Long, favorite: Boolean) = callUnit {
        if (favorite) client.put(url("/api/favorites/$listingId")) else client.delete(url("/api/favorites/$listingId"))
    }

    override suspend fun conversations(): List<ConversationDto> = call { client.get(url("/api/conversations")) }

    override suspend fun startConversation(listingId: Long): ConversationDto =
        call { client.post(url("/api/conversations")) { json(StartConversationRequest(listingId)) } }

    override suspend fun messages(conversationId: Long, beforeId: Long?, limit: Int): List<MessageDto> = call {
        client.get(url("/api/conversations/$conversationId/messages")) {
            beforeId?.let { parameter("before", it) }
            parameter("limit", limit)
        }
    }

    override suspend fun sendMessage(conversationId: Long, text: String): MessageDto =
        call { client.post(url("/api/conversations/$conversationId/messages")) { json(SendMessageRequest(text)) } }

    override fun chatEvents(): Flow<ChatEvent> = channelFlow {
        val wsUrl = url("/api/ws").replaceFirst("http", "ws")
        var attempt = 0
        while (true) {
            try {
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
            } catch (_: Exception) {
                // Network drop or server restart: fall through to the backoff below.
            }
            attempt++
            delay(min(reconnectDelayMs shl min(attempt, 5), 30_000))
        }
    }

    private inline fun <reified T> HttpRequestBuilder.json(body: T) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend inline fun <reified T> call(block: () -> HttpResponse): T = check(block()).body()

    private suspend inline fun callUnit(block: () -> HttpResponse) {
        check(block())
    }

    private suspend fun check(response: HttpResponse): HttpResponse {
        if (response.status.isSuccess()) return response
        val error = runCatching { TezgahJson.decodeFromString(ErrorResponse.serializer(), response.bodyAsText()) }.getOrNull()
        val apiError = ApiError(
            status = response.status.value,
            code = error?.code ?: "http_${response.status.value}",
            message = error?.message ?: response.status.description,
            fields = error?.fields.orEmpty(),
        )
        // An expired or revoked token signs the user out; the UI reacts to the session going away.
        if (apiError.isUnauthorized && response.call.request.headers[HttpHeaders.Authorization] != null) {
            session.clear()
        }
        throw apiError
    }
}
