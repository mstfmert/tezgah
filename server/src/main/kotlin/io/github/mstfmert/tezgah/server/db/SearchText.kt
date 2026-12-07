package io.github.mstfmert.tezgah.server.db

import java.util.Locale

/**
 * Folds text for search: Turkish-aware lower-casing, then the Turkish letters mapped to their
 * ASCII base. "İSTANBUL", "Istanbul" and "istanbul" all match, and so do "ütü" and "utu".
 */
object SearchText {
    private val turkish = Locale.forLanguageTag("tr")
    private val map = mapOf('ı' to 'i', 'ğ' to 'g', 'ü' to 'u', 'ş' to 's', 'ö' to 'o', 'ç' to 'c', 'â' to 'a', 'î' to 'i', 'û' to 'u')

    fun fold(value: String): String {
        val lower = value.trim().lowercase(turkish).replace("i̇", "i")
        return buildString(lower.length) {
            for (ch in lower) append(map[ch] ?: ch)
        }.replace(Regex("\\s+"), " ")
    }

    /** Search terms with LIKE wildcards removed, so user input can never widen a query. */
    fun terms(query: String): List<String> =
        fold(query).replace("%", "").replace("_", "").split(' ').filter { it.isNotBlank() }.take(5)
}
