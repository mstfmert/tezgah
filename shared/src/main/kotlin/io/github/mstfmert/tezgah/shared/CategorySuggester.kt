package io.github.mstfmert.tezgah.shared

import java.util.Locale

/**
 * Suggests categories from a listing title, so the seller picks one tap instead of walking a tree.
 * Runs on the phone with no network; a keyword match in the title scores higher the longer it is.
 */
class CategorySuggester(private val catalog: CatalogDto) {
    private class Keyword(val raw: String, val folded: String)

    private val index: List<Pair<CategoryDto, List<Keyword>>> = catalog.postableLeaves().map { category ->
        category to (category.keywords + category.nameTr)
            .map { Keyword(it.lowercase(TURKISH), TurkishText.fold(it)) }
            .filter { it.folded.isNotBlank() }
    }

    fun suggest(title: String, limit: Int = 3): List<CategoryDto> {
        val text = " " + TurkishText.fold(title).filter { it.isLetterOrDigit() || it == ' ' } + " "
        if (text.isBlank()) return emptyList()
        val words = text.trim().split(' ').toSet()
        val raw = title.lowercase(TURKISH)
        val rawRoot = title.lowercase(Locale.ROOT) // "IPHONE" lowercases to "ıphone" in Turkish
        // A title typed with Turkish letters tells "masa" (table) from "maşa" (curling iron); one
        // typed without them doesn't, so only then do folded matches count in full.
        val typedTurkish = title.any { it in TURKISH_LETTERS }

        val scored = index.mapNotNull { (category, keywords) ->
            var score = 0
            for (keyword in keywords) {
                val folded = keyword.folded
                var points = when {
                    // A whole word or phrase match counts most ("cep telefonu" in "satılık cep telefonu").
                    text.contains(" $folded ") -> 10 + folded.length

                    // A word that starts with the keyword: "bisikletim", "telefonlar".
                    !folded.contains(' ') && folded.length >= 4 && words.any { it.startsWith(folded) } -> 5 + folded.length

                    else -> 0
                }
                if (points > 0 && typedTurkish && !raw.contains(keyword.raw) && !rawRoot.contains(keyword.raw)) points /= 2
                score += points
            }
            if (score > 0) category to score else null
        }
        val best = scored.maxOfOrNull { it.second } ?: return emptyList()
        return scored
            // Weak matches next to a strong one are noise ("abajur" should not also offer furniture).
            .filter { it.second * 2 >= best }
            .sortedWith(compareByDescending<Pair<CategoryDto, Int>> { it.second }.thenBy { it.first.sortOrder })
            .take(limit)
            .map { it.first }
    }

    private companion object {
        val TURKISH: Locale = Locale.forLanguageTag("tr")
        const val TURKISH_LETTERS = "çğıöşüÇĞİÖŞÜ"
    }
}
