package io.github.mstfmert.tezgah.notify

import io.github.mstfmert.tezgah.data.WebLinks
import java.net.URI

/**
 * Addresses the navigation graph answers to. Web links come from outside (a shared listing);
 * `tezgah://` links are only ever sent to MainActivity explicitly, from the app's own notifications,
 * so no other app can open private screens through them.
 */
object DeepLinks {
    /** Host (and port) of the shared listing links, as the manifest claims it. */
    private val webAuthority: String = URI(WebLinks.base).rawAuthority

    /** Shared links are https in production; http only reaches a local development server. */
    val listingBases: List<String> = listOf("https", "http").map { "$it://$webAuthority/listing" }

    const val HOME = "tezgah://home"
    const val CHAT_BASE = "tezgah://chat"

    fun chat(conversationId: String): String = "$CHAT_BASE/$conversationId"

    /** A saved search, opened from the home-screen widget; the home screen runs it. */
    const val SAVED_SEARCH_BASE = "tezgah://home/saved"

    fun savedSearch(id: String): String = "$SAVED_SEARCH_BASE/$id"

    // The data a new-message push carries (the server's PushDelivery).
    const val PUSH_TYPE = "type"
    const val PUSH_CONVERSATION = "conversationId"
    private const val PUSH_CHAT_MESSAGE = "chat_message"

    /** The conversation a push is about, or null when it is some other kind or the id looks wrong. */
    fun conversationFromPush(type: String?, conversationId: String?): String? = conversationId?.takeIf { id ->
        type == PUSH_CHAT_MESSAGE && id.isNotEmpty() && id.length <= MAX_ID_LENGTH && id.all { it.isLetterOrDigit() || it == '-' }
    }

    private const val MAX_ID_LENGTH = 64
}
