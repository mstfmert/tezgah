package io.github.mstfmert.tezgah.shared

/**
 * Turkish-aware text folding, used for search, category suggestions and safety checks.
 * "İSTANBUL", "Istanbul" and "istanbul" all fold to "istanbul", and "ütü" to "utu".
 *
 * Written without java.util.Locale so the result is identical on every JVM and on Android.
 */
object TurkishText {
    private val fold = mapOf(
        'İ' to 'i', 'I' to 'i', 'ı' to 'i', 'Ğ' to 'g', 'ğ' to 'g', 'Ü' to 'u', 'ü' to 'u',
        'Ş' to 's', 'ş' to 's', 'Ö' to 'o', 'ö' to 'o', 'Ç' to 'c', 'ç' to 'c',
        'Â' to 'a', 'â' to 'a', 'Î' to 'i', 'î' to 'i', 'Û' to 'u', 'û' to 'u',
    )
    private const val COMBINING_DOT = '̇'
    private val spaces = Regex("\\s+")

    /** Lower-case with Turkish rules (I → ı, İ → i) but keep the Turkish letters. */
    fun lower(value: String): String = buildString(value.length) {
        for (ch in value) {
            when (ch) {
                'I' -> append('ı')
                'İ' -> append('i')
                COMBINING_DOT -> Unit
                else -> append(ch.lowercaseChar())
            }
        }
    }.replace(spaces, " ").trim()

    /** Lower-case and map Turkish letters to their ASCII base. */
    fun fold(value: String): String = buildString(value.length) {
        for (ch in value) {
            if (ch == COMBINING_DOT) continue
            append(fold[ch] ?: ch.lowercaseChar())
        }
    }.replace(spaces, " ").trim()

    /**
     * Search terms: folded, only letters and digits, at most [max] terms. The result is safe to put
     * into a full-text query because no operator characters survive.
     */
    fun terms(query: String, max: Int = 6): List<String> =
        fold(query).split(' ')
            .map { term -> term.filter { it.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(max)

    // Folded plural, possessive and case endings, longest first.
    private val suffixes = listOf(
        "larimiz", "lerimiz", "lariniz", "leriniz", "lari", "leri", "larin", "lerin", "lar", "ler",
        "imiz", "umuz", "iniz", "unuz", "ndan", "nden", "dan", "den", "tan", "ten", "nin", "nun",
        "im", "um", "in", "un", "da", "de", "ta", "te", "ya", "ye", "yi", "yu", "i", "u", "a", "e",
    )

    /**
     * A folded search term with up to two common Turkish endings taken off, never shorter than four
     * letters: "telefonlarım" → "telefon", "bisikleti" → "bisiklet", "kilim" stays "kilim" (not "kil").
     * Search matches it as the start of a word, so it finds every form of the word. Deliberately
     * simpler than a full stemmer, whose guesses ("koltuk" → "kol") match unrelated words.
     */
    fun searchStem(term: String): String {
        var word = fold(term)
        repeat(2) {
            val suffix = suffixes.firstOrNull { word.endsWith(it) && word.length - it.length >= MIN_STEM } ?: return word
            word = word.dropLast(suffix.length)
        }
        return word
    }

    private const val MIN_STEM = 4
}
