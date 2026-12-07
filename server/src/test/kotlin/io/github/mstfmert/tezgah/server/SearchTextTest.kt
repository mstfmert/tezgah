package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.server.db.SearchText
import org.junit.Test

class SearchTextTest {
    @Test
    fun foldsTurkishLettersAndCase() {
        assertThat(SearchText.fold("İSTANBUL")).isEqualTo("istanbul")
        assertThat(SearchText.fold("Istanbul")).isEqualTo("istanbul")
        assertThat(SearchText.fold("ÇĞİÖŞÜ çğıöşü")).isEqualTo("cgiosu cgiosu")
        assertThat(SearchText.fold("  çok   boşluk ")).isEqualTo("cok bosluk")
    }

    @Test
    fun termsDropWildcardsAndCapCount() {
        assertThat(SearchText.terms("50% indirim_li")).containsExactly("50", "indirimli").inOrder()
        assertThat(SearchText.terms("a b c d e f g")).hasSize(5)
        assertThat(SearchText.terms("   ")).isEmpty()
    }
}
