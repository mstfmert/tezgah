package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TurkishTextTest {
    @Test
    fun foldsTurkishLettersAndCase() {
        assertThat(TurkishText.fold("İSTANBUL")).isEqualTo("istanbul")
        assertThat(TurkishText.fold("ISPARTA")).isEqualTo("isparta")
        assertThat(TurkishText.fold("  Ütü   Çağ  ")).isEqualTo("utu cag")
        assertThat(TurkishText.lower("IŞIK İzmir")).isEqualTo("ışık izmir")
    }

    @Test
    fun termsKeepOnlyLettersAndDigits() {
        assertThat(TurkishText.terms("iPhone 13 & 'Pro' | !:*")).containsExactly("iphone", "13", "pro").inOrder()
        assertThat(TurkishText.terms("a b c d e f g h", max = 3)).hasSize(3)
        assertThat(TurkishText.terms("   ")).isEmpty()
    }

    @Test
    fun searchStemTakesOffCommonEndingsOnly() {
        val stems = listOf("telefonlarım", "telefonu", "telefon", "Koltuklar", "bisikleti", "kilim", "masa", "çamaşır", "iPhone", "128")
            .associateWith { TurkishText.searchStem(it) }
        assertThat(stems).containsExactly(
            "telefonlarım", "telefon", "telefonu", "telefon", "telefon", "telefon", "Koltuklar", "koltuk",
            "bisikleti", "bisiklet", "kilim", "kilim", "masa", "masa", "çamaşır", "camasir", "iPhone", "iphon", "128", "128",
        )
    }
}
