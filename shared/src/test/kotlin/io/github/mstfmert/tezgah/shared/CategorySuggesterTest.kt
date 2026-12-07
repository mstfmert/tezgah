package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CategorySuggesterTest {
    private val suggester = CategorySuggester(DefaultCatalog.catalog)

    private fun first(title: String) = suggester.suggest(title).firstOrNull()?.id

    @Test
    fun suggestsFromCommonTitles() {
        assertThat(first("iPhone 13 128 GB temiz")).isEqualTo("electronics.phones")
        assertThat(first("ÇAMAŞIR MAKİNESİ Arçelik 9 kg")).isEqualTo("appliances.large")
        assertThat(first("Çocuk bisikleti 20 jant")).isEqualTo("sports.bikes")
        assertThat(first("3'lü koltuk takımı")).isEqualTo("home.furniture")
        assertThat(first("PS5 + 2 kol")).isEqualTo("electronics.gaming")
        assertThat(first("Kış lastiği 205/55 R16")).isEqualTo("auto_parts.tires")
    }

    @Test
    fun matchesWithoutTurkishLetters() {
        assertThat(first("camasir makinesi")).isEqualTo("appliances.large")
    }

    @Test
    fun noSuggestionForUnknownWordsOrInactiveCategories() {
        assertThat(suggester.suggest("xyzzy qwerty")).isEmpty()
        assertThat(suggester.suggest("").isEmpty()).isTrue()
        assertThat(suggester.suggest("otomobil satılık").map { it.id }).doesNotContain("vehicles.cars")
    }

    @Test
    fun returnsAtMostThree() {
        assertThat(suggester.suggest("telefon kılıf şarj kablo tablet laptop").size).isAtMost(3)
    }

    @Test
    fun aCompoundNameGoesToItsHeadNoun() {
        // "Masa lambası" is a lamp, not a table.
        assertThat(first("Masa lambası")).isEqualTo("home.lighting")
        assertThat(first("Masa lambasi abajur")).isEqualTo("home.lighting")
    }

    @Test
    fun turkishLettersSeparateWordsThatFoldTheSame() {
        // "masa" and "maşa" fold to the same letters; typed with Turkish letters, "masa" is a table.
        assertThat(suggester.suggest("Yemek masası").map { it.id }).doesNotContain("beauty.devices")
        assertThat(first("Saç maşası")).isEqualTo("beauty.devices")
    }

    @Test
    fun weakMatchesAreDroppedNextToAStrongOne() {
        assertThat(suggester.suggest("Masa lambasi abajur").map { it.id }).containsExactly("home.lighting")
    }
}
