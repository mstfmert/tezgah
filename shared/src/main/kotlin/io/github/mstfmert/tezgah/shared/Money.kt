package io.github.mstfmert.tezgah.shared

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** Formats and parses prices. Prices are whole kuruş everywhere; the UI works in lira. */
object Money {
    private const val KURUS_PER_LIRA = 100
    private val turkish = Locale.forLanguageTag("tr-TR")

    fun format(kurus: Long, locale: Locale = turkish): String {
        val format = NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("TRY")
            val whole = kurus % KURUS_PER_LIRA == 0L
            minimumFractionDigits = if (whole) 0 else 2
            maximumFractionDigits = if (whole) 0 else 2
        }
        return format.format(kurus.toDouble() / KURUS_PER_LIRA)
    }

    /** Parses what a user types in a lira field ("1.250", "1250", "1250,50"). Null if it isn't a price. */
    fun parseLira(input: String): Long? {
        val cleaned = input.trim().replace(" ", "").replace("₺", "")
        if (cleaned.isEmpty()) return null
        val normalized = when {
            cleaned.contains(',') -> cleaned.replace(".", "").replace(',', '.')
            cleaned.count { it == '.' } == 1 && cleaned.substringAfter('.').length <= 2 -> cleaned
            else -> cleaned.replace(".", "")
        }
        val value = normalized.toBigDecimalOrNull() ?: return null
        if (value.signum() < 0 || value.scale() > 2) return null
        return runCatching { value.movePointRight(2).longValueExact() }.getOrNull()
    }
}
