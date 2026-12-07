package io.github.mstfmert.tezgah.data.remote

/**
 * Proves to the server that a request comes from the real app on a real device (Google Play
 * Integrity). Asked only before calls that cost money, such as sending an SMS code.
 */
fun interface IntegrityTokens {
    /** A token bound to [requestHash], or null when none can be made; the server then decides. */
    suspend fun token(requestHash: String): String?

    companion object {
        val None = IntegrityTokens { null }
    }
}
