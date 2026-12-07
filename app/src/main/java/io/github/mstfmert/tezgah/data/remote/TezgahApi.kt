package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.AppConfigDto
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.PriceHintDto
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.ReportRequest
import io.github.mstfmert.tezgah.shared.SessionDto
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import io.github.mstfmert.tezgah.shared.UserDto
import kotlinx.coroutines.flow.Flow

/** The catalog, or null when the server says the cached copy (by ETag) is still current. */
data class CatalogResponse(val catalog: CatalogDto?, val etag: String?)

/** The server's v1 API. Every call throws [ApiError] or an IOException on failure. */
interface TezgahApi {
    // Public
    suspend fun config(): AppConfigDto
    suspend fun catalog(etag: String?): CatalogResponse

    // Auth
    suspend fun register(request: RegisterRequest): AuthResponse
    suspend fun login(request: LoginRequest): AuthResponse
    suspend fun refresh(refreshToken: String): AuthTokens
    suspend fun logout()
    suspend fun logoutAll()

    // Account
    suspend fun me(): MeDto
    suspend fun updateMe(request: UpdateMeRequest): MeDto
    suspend fun deleteAccount(password: String)
    suspend fun exportData(): String
    suspend fun sessions(): List<SessionDto>
    suspend fun revokeSession(id: String)

    // Listings
    suspend fun listings(query: ListingQuery, cursor: String?, limit: Int): ListingPage
    suspend fun listing(id: String): ListingDto
    suspend fun createListing(request: CreateListingRequest, idempotencyKey: String): ListingDto
    suspend fun updateListing(id: String, request: UpdateListingRequest): ListingDto
    suspend fun deleteListing(id: String)
    suspend fun uploadPhoto(listingId: String, bytes: ByteArray, mimeType: String): PhotoDto
    suspend fun myListings(): List<ListingDto>
    suspend fun user(id: String): UserDto
    suspend fun userListings(id: String): List<ListingDto>
    suspend fun priceHint(categoryId: String): PriceHintDto

    suspend fun favorites(): List<ListingDto>
    suspend fun setFavorite(listingId: String, favorite: Boolean)

    // Chat
    suspend fun conversations(): List<ConversationDto>
    suspend fun conversation(id: String): ConversationDto
    suspend fun startConversation(listingId: String): ConversationDto
    suspend fun messages(conversationId: String, afterSeq: Long? = null, beforeSeq: Long? = null, limit: Int = 50): List<MessageDto>
    suspend fun sendMessage(conversationId: String, text: String, clientMessageId: String): MessageDto
    suspend fun markRead(conversationId: String, upToSeq: Long)

    /** Chat events for the signed-in user. Reconnects with backoff until the collector stops. */
    fun chatEvents(): Flow<ChatEvent>

    // Trust and safety
    suspend fun report(request: ReportRequest)
    suspend fun block(userId: String)
    suspend fun unblock(userId: String)
    suspend fun blockedUsers(): List<UserDto>
}
