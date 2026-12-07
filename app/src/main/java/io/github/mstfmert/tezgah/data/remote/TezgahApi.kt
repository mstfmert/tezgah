package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingPage
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.UpdateListingRequest
import kotlinx.coroutines.flow.Flow

/** The server's HTTP and WebSocket API. Every call throws [ApiError] or an IOException on failure. */
interface TezgahApi {
    suspend fun register(request: RegisterRequest): AuthResponse
    suspend fun login(request: LoginRequest): AuthResponse

    suspend fun listings(query: ListingQuery, cursor: String?, limit: Int): ListingPage
    suspend fun listing(id: Long): ListingDto
    suspend fun createListing(request: CreateListingRequest): ListingDto
    suspend fun updateListing(id: Long, request: UpdateListingRequest): ListingDto
    suspend fun deleteListing(id: Long)
    suspend fun uploadPhoto(listingId: Long, bytes: ByteArray, mimeType: String): ListingDto
    suspend fun myListings(): List<ListingDto>

    suspend fun favorites(): List<ListingDto>
    suspend fun setFavorite(listingId: Long, favorite: Boolean)

    suspend fun conversations(): List<ConversationDto>
    suspend fun startConversation(listingId: Long): ConversationDto
    suspend fun messages(conversationId: Long, beforeId: Long? = null, limit: Int = 50): List<MessageDto>
    suspend fun sendMessage(conversationId: Long, text: String): MessageDto

    /** Chat events for the signed-in user. Reconnects with backoff until the collector stops. */
    fun chatEvents(): Flow<ChatEvent>
}
