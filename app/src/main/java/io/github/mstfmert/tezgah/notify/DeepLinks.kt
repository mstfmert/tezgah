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
}
