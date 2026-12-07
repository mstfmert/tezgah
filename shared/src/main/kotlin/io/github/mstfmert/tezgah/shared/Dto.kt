package io.github.mstfmert.tezgah.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire format shared by the Android app and the server. Prices are whole kuruş (1 TL = 100 kuruş)
// so money never goes through floating point. Timestamps are epoch milliseconds (UTC).

@Serializable
data class RegisterRequest(val email: String, val password: String, val displayName: String)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class AuthResponse(val token: String, val user: UserDto)

@Serializable
data class UserDto(val id: Long, val displayName: String, val memberSince: Long)

@Serializable
enum class Category { ELECTRONICS, HOME, FASHION, VEHICLES, HOBBY, BOOKS, KIDS, OTHER }

@Serializable
enum class ItemCondition { NEW, LIKE_NEW, GOOD, FAIR }

@Serializable
enum class ListingStatus { ACTIVE, SOLD }

@Serializable
enum class SortOrder { NEWEST, PRICE_ASC, PRICE_DESC }

@Serializable
data class ListingDto(
    val id: Long,
    val sellerId: Long,
    val sellerName: String,
    val title: String,
    val description: String,
    val priceKurus: Long,
    val category: Category,
    val condition: ItemCondition,
    val city: String,
    val status: ListingStatus,
    /** Paths relative to the server root, e.g. `/images/abc.jpg`. */
    val photoUrls: List<String>,
    val createdAt: Long,
    val isFavorite: Boolean = false,
)

@Serializable
data class CreateListingRequest(
    val title: String,
    val description: String,
    val priceKurus: Long,
    val category: Category,
    val condition: ItemCondition,
    val city: String,
)

@Serializable
data class UpdateListingRequest(
    val title: String? = null,
    val description: String? = null,
    val priceKurus: Long? = null,
    val status: ListingStatus? = null,
)

@Serializable
data class ListingPage(val items: List<ListingDto>, val nextCursor: String?)

@Serializable
data class ConversationDto(
    val id: Long,
    val listingId: Long,
    val listingTitle: String,
    val listingPhotoUrl: String?,
    val otherUserId: Long,
    val otherUserName: String,
    val lastMessage: String?,
    val lastMessageAt: Long?,
    val unreadCount: Int,
)

@Serializable
data class MessageDto(
    val id: Long,
    val conversationId: Long,
    val senderId: Long,
    val text: String,
    val sentAt: Long,
)

@Serializable
data class StartConversationRequest(val listingId: Long)

@Serializable
data class SendMessageRequest(val text: String)

@Serializable
data class ErrorResponse(val code: String, val message: String, val fields: List<FieldError> = emptyList())

/** Events the server pushes over the chat WebSocket. */
@Serializable
sealed interface ChatEvent {
    @Serializable
    @SerialName("message")
    data class NewMessage(val message: MessageDto) : ChatEvent
}

/** JSON settings used on both ends of the wire. */
val TezgahJson: kotlinx.serialization.json.Json = kotlinx.serialization.json.Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    classDiscriminator = "type"
}
