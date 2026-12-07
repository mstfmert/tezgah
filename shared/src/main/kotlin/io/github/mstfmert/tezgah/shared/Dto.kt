package io.github.mstfmert.tezgah.shared

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire format shared by the Android app and the server (API v1).
// - IDs are UUIDv7 strings: unguessable, but still time-ordered for indexes.
// - Prices are whole kuruş (1 TL = 100 kuruş) so money never goes through floating point.
// - Timestamps are epoch milliseconds (UTC).

// ---------- Accounts and sessions ----------

@Serializable
data class RegisterRequest(
    val email: String,
    val password: String,
    val displayName: String,
    /** The user saw the privacy notice (KVKK aydınlatma metni). Registration is refused without it. */
    val acceptedPrivacyNotice: Boolean = false,
    /** Separate, optional consent for marketing messages. Never required. */
    val marketingConsent: Boolean = false,
)

@Serializable
data class LoginRequest(val email: String, val password: String)

/**
 * A short-lived access token for API calls and a long-lived refresh token that is rotated on every
 * use. Reusing an old refresh token revokes the whole session.
 */
@Serializable
data class AuthTokens(val accessToken: String, val refreshToken: String, val accessExpiresAt: Long)

@Serializable
data class AuthResponse(val tokens: AuthTokens, val user: UserDto)

@Serializable
data class RefreshRequest(val refreshToken: String)

/**
 * Public profile: safe to show to anyone. Never contains email, phone or location; only whether
 * the person confirmed a phone number by SMS.
 */
@Serializable
data class UserDto(val id: String, val displayName: String, val memberSince: Long, val phoneVerified: Boolean = false)

/** The signed-in user's own account, including private fields. */
@Serializable
data class MeDto(
    val id: String,
    val displayName: String,
    val email: String,
    val memberSince: Long,
    val marketingConsent: Boolean,
    /** The verified mobile number as `+905XXXXXXXXX`; null until one is confirmed by SMS. */
    val phone: String? = null,
)

@Serializable
data class UpdateMeRequest(val displayName: String? = null, val marketingConsent: Boolean? = null)

@Serializable
data class DeleteAccountRequest(val password: String)

/** One signed-in device, for the "active sessions" screen. */
@Serializable
data class SessionDto(val id: String, val deviceName: String, val createdAt: Long, val lastUsedAt: Long, val current: Boolean)

// ---------- App configuration ----------

@Serializable
data class AppConfigDto(
    /** Builds below this must update before they can be used. */
    val minVersionCode: Int,
    /** Changes whenever the category catalog changes, so clients know when to refetch it. */
    val catalogVersion: String,
)

// ---------- Listings ----------

@Serializable
enum class ItemCondition { NEW, LIKE_NEW, GOOD, FAIR }

@Serializable
enum class ListingStatus {
    ACTIVE,
    SOLD,

    /** The seller is holding it for a buyer. Still listed, with a badge, and still open to messages. */
    RESERVED,

    /** Hidden after several reports until a moderator looks at it. */
    UNDER_REVIEW,

    /** Deleted by the seller or with the account. Only shown inside existing conversations. */
    REMOVED,
}

@Serializable
enum class SortOrder { NEWEST, PRICE_ASC, PRICE_DESC }

@Serializable
data class PhotoDto(
    /** Large image (longest side ≤ 1600 px), relative to the server root. */
    val url: String,
    /** Small image for cards (longest side ≤ 480 px). */
    val thumbUrl: String,
    val width: Int,
    val height: Int,
    /** Base64 ThumbHash: a ~25 byte blurred preview shown while the image loads. */
    val thumbHash: String? = null,
)

@Serializable
data class ListingDto(
    val id: String,
    val seller: UserDto,
    val title: String,
    val description: String,
    val priceKurus: Long,
    val negotiable: Boolean,
    val categoryId: String,
    val condition: ItemCondition,
    val city: String,
    val district: String,
    val attributes: Map<String, String> = emptyMap(),
    val status: ListingStatus,
    val photos: List<PhotoDto>,
    val createdAt: Long,
    val updatedAt: Long,
    val isFavorite: Boolean = false,
    val favoriteCount: Int = 0,
)

@Serializable
data class CreateListingRequest(
    val title: String,
    val description: String,
    val priceKurus: Long,
    val categoryId: String,
    val condition: ItemCondition,
    val city: String,
    val district: String = "",
    val negotiable: Boolean = true,
    val attributes: Map<String, String> = emptyMap(),
)

@Serializable
data class UpdateListingRequest(
    val title: String? = null,
    val description: String? = null,
    val priceKurus: Long? = null,
    val negotiable: Boolean? = null,
    val status: ListingStatus? = null,
    val attributes: Map<String, String>? = null,
)

@Serializable
data class ListingPage(val items: List<ListingDto>, val nextCursor: String?)

/** A price hint from similar active listings, used on the "set your price" step. */
@Serializable
data class PriceHintDto(val categoryId: String, val sampleSize: Int, val lowKurus: Long?, val medianKurus: Long?, val highKurus: Long?)

// ---------- Chat ----------

@Serializable
data class ConversationDto(
    val id: String,
    val listingId: String,
    val listingTitle: String,
    val listingPhotoUrl: String?,
    val listingPriceKurus: Long,
    val listingStatus: ListingStatus,
    /** Whether the seller takes offers; the buyer sees "Make an offer" only then. */
    val listingNegotiable: Boolean = true,
    val otherUser: UserDto,
    /** True when the signed-in user is the seller in this conversation. */
    val isSeller: Boolean,
    val lastMessage: String?,
    val lastMessageAt: Long?,
    val lastSeq: Long,
    val unreadCount: Int,
    val blockedByMe: Boolean = false,
    val blockedMe: Boolean = false,
    /** Set when the last message is an offer or an answer to one; the app writes its own preview then. */
    val lastMessageKind: MessageKind? = null,
    val lastSystemCode: SystemMessageCode? = null,
    val lastAmountKurus: Long? = null,
)

@Serializable
enum class MessageKind {
    TEXT,

    /**
     * Written by the server, never by a user. Clients render these from [MessageDto.systemCode] in a
     * distinct style, so a user can't fake "payment received" or "verified by Tezgah" in a bubble.
     */
    SYSTEM,

    /** A price a buyer proposes; the seller accepts or declines it. Carries [MessageDto.amountKurus]. */
    OFFER,
}

@Serializable
enum class SystemMessageCode {
    SAFETY_TIPS,
    LISTING_SOLD,
    LISTING_REMOVED,
    LISTING_PRICE_CHANGED,

    /** The seller's answer to an offer: [MessageDto.replyTo] names the offer, [MessageDto.amountKurus] repeats it. */
    OFFER_ACCEPTED,
    OFFER_DECLINED,
}

/** Risk signals found in a message. Recipients see a warning; links are never clickable without one. */
@Serializable
enum class SafetyFlag {
    /** Phone number or email address. */
    CONTACT_INFO,
    EXTERNAL_LINK,

    /** IBAN, card number or a request for bank details. */
    BANK_DETAILS,

    /** Asks to move to WhatsApp, Telegram, Instagram and similar. */
    OFF_PLATFORM,

    /** Deposit (kapora), prepayment, "notary fee", shipping fee up front. */
    ADVANCE_PAYMENT,

    /** Mentions a "secure payment" page or link: the most common scam in Turkey. */
    PAYMENT_PAGE,

    /** A Turkish ID number (TCKN). */
    ID_NUMBER,
}

@Serializable
data class MessageDto(
    val id: String,
    val conversationId: String,
    /** Increases by one per message in a conversation. Clients sync with "after seq N". */
    val seq: Long,
    /** Null for system messages. */
    val senderId: String?,
    val kind: MessageKind = MessageKind.TEXT,
    val text: String = "",
    val systemCode: SystemMessageCode? = null,
    val sentAt: Long,
    val safety: List<SafetyFlag> = emptyList(),
    /** The sender's own id for this message, so a retried send never creates a duplicate. */
    val clientMessageId: String? = null,
    /** The offered price, on offers and on the answers to them. */
    val amountKurus: Long? = null,
    /** The offer an answer is about. */
    val replyTo: String? = null,
)

@Serializable
data class StartConversationRequest(val listingId: String)

@Serializable
data class SendMessageRequest(val text: String, val clientMessageId: String)

@Serializable
data class SendOfferRequest(val amountKurus: Long, val clientMessageId: String)

@Serializable
data class RespondOfferRequest(val accept: Boolean)

/** Where an offer stands. Never stored: it follows from the messages after the offer. */
enum class OfferStatus { PENDING, ACCEPTED, DECLINED, SUPERSEDED }

/**
 * The status of every offer in [messages] (ordered by seq), keyed by offer id. An answer closes the
 * offer it replies to; a newer offer from the same buyer replaces their older pending one.
 */
fun offerStatuses(messages: List<MessageDto>): Map<String, OfferStatus> {
    val status = LinkedHashMap<String, OfferStatus>()
    val pendingBySender = HashMap<String?, String>()
    for (message in messages) {
        when {
            message.kind == MessageKind.OFFER -> {
                pendingBySender.put(message.senderId, message.id)?.let { older ->
                    if (status[older] == OfferStatus.PENDING) status[older] = OfferStatus.SUPERSEDED
                }
                status[message.id] = OfferStatus.PENDING
            }

            message.replyTo != null && message.systemCode == SystemMessageCode.OFFER_ACCEPTED ->
                status[message.replyTo] = OfferStatus.ACCEPTED

            message.replyTo != null && message.systemCode == SystemMessageCode.OFFER_DECLINED ->
                status[message.replyTo] = OfferStatus.DECLINED
        }
    }
    return status
}

@Serializable
data class ReadRequest(val upToSeq: Long)

/** One-time, 30-second ticket for opening the WebSocket, so long-lived tokens never go in a URL. */
@Serializable
data class WsTicketDto(val ticket: String, val expiresAt: Long)

/** Events the server pushes over the chat WebSocket. */
@Serializable
sealed interface ChatEvent {
    @Serializable
    @SerialName("message")
    data class NewMessage(val message: MessageDto) : ChatEvent

    @Serializable
    @SerialName("read")
    data class Read(val conversationId: String, val userId: String, val upToSeq: Long) : ChatEvent
}

// ---------- Trust and safety ----------

@Serializable
enum class ReportTarget { LISTING, USER, MESSAGE }

@Serializable
enum class ReportReason { SCAM, FAKE_LISTING, PROHIBITED_ITEM, HARASSMENT, SPAM, OTHER }

@Serializable
data class ReportRequest(
    val target: ReportTarget,
    val targetId: String,
    val reason: ReportReason,
    val details: String = "",
)

// ---------- Errors ----------

@Serializable
data class ErrorResponse(val code: String, val message: String, val fields: List<FieldError> = emptyList())

/** JSON settings used on both ends of the wire. */
val TezgahJson: kotlinx.serialization.json.Json = kotlinx.serialization.json.Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    classDiscriminator = "type"
}

// ---------- Saved searches ----------

/** A search the user saved, with how many matching listings arrived since they last opened it. */
@Serializable
data class SavedSearchDto(
    val id: String,
    /** The query as [ListingQuery.toParameters] writes it; read it back with [listingQueryOf]. */
    val parameters: Map<String, String>,
    val createdAt: Long,
    /** Capped at [Rules.SAVED_SEARCH_NEW_CAP]; the app shows "20+" at the cap. */
    val newCount: Int = 0,
)

@Serializable
data class SaveSearchRequest(val parameters: Map<String, String>)

// ---------- Phone verification ----------

/** Asks for an SMS code: to confirm a number on your account, or to sign in with it. */
@Serializable
data class PhoneCodeRequest(val phone: String)

/** A code was sent (or, for sign-in, would have been): when it stops working and when another can be asked for. */
@Serializable
data class PhoneCodeSent(val expiresAt: Long, val resendAt: Long)

/** The code from the SMS, with the number it was sent to. */
@Serializable
data class PhoneCodeCheck(val phone: String, val code: String)

// ---------- Push notifications ----------

/** Registers this installation's Firebase token for the signed-in session. */
@Serializable
data class PushTokenRequest(val token: String)
