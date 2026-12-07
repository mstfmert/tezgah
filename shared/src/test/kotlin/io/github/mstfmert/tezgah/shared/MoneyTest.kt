package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MoneyTest {
    @Test
    fun `parses the ways people type lira`() {
        assertThat(Money.parseLira("1250")).isEqualTo(1250_00L)
        assertThat(Money.parseLira("1.250")).isEqualTo(1250_00L)
        assertThat(Money.parseLira("1.250.000")).isEqualTo(1_250_000_00L)
        assertThat(Money.parseLira("1250,50")).isEqualTo(1250_50L)
        assertThat(Money.parseLira("1.250,5")).isEqualTo(1250_50L)
        assertThat(Money.parseLira("99.90")).isEqualTo(99_90L)
        assertThat(Money.parseLira(" ₺ 300 ")).isEqualTo(300_00L)
    }

    @Test
    fun `rejects what is not a price`() {
        assertThat(Money.parseLira("")).isNull()
        assertThat(Money.parseLira("abc")).isNull()
        assertThat(Money.parseLira("-5")).isNull()
        assertThat(Money.parseLira("1,234")).isNull() // three decimals
        assertThat(Money.parseLira("1,2,3")).isNull()
    }

    @Test
    fun `formats whole lira without decimals and keeps kurus when present`() {
        val whole = Money.format(2500_00)
        assertThat(whole).contains("2.500")
        assertThat(whole).doesNotContain(",")
        assertThat(Money.format(2500_50)).contains("2.500,50")
    }
}
