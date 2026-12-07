package io.github.mstfmert.tezgah.shared

/**
 * Turkish mobile numbers only: Tezgah sends verification codes by SMS and is a Turkey-only
 * marketplace, so landlines and foreign numbers are refused up front.
 */
object PhoneNumbers {
    private const val COUNTRY = "90"
    private const val NATIONAL_LENGTH = 10

    /**
     * Returns the number as `+905XXXXXXXXX`, or null when it isn't a Turkish mobile number.
     * Accepts what people type: `0532 123 45 67`, `+90 (532) 123-45-67`, `5321234567`.
     */
    fun normalize(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.any { !it.isDigit() && it !in " +-(). " }) return null
        if (trimmed.drop(1).contains('+')) return null
        var digits = trimmed.filter { it.isDigit() }
        digits = when {
            digits.length == NATIONAL_LENGTH + 2 && digits.startsWith(COUNTRY) -> digits.drop(2)
            digits.length == NATIONAL_LENGTH + 1 && digits.startsWith("0") -> digits.drop(1)
            digits.length == NATIONAL_LENGTH + 4 && digits.startsWith("00$COUNTRY") -> digits.drop(4)
            else -> digits
        }
        if (digits.length != NATIONAL_LENGTH || digits[0] != '5') return null
        return "+$COUNTRY$digits"
    }

    /** `+905321234567` → `0532 123 45 67`, the way numbers are written in Turkey. */
    fun format(e164: String): String {
        val n = e164.removePrefix("+$COUNTRY")
        if (n.length != NATIONAL_LENGTH) return e164
        return "0${n.substring(0, 3)} ${n.substring(3, 6)} ${n.substring(6, 8)} ${n.substring(8)}"
    }

    /** `+905321234567` → `0532 *** ** 67`: enough to recognise your own number, not to call it. */
    fun mask(e164: String): String {
        val n = e164.removePrefix("+$COUNTRY")
        if (n.length != NATIONAL_LENGTH) return "***"
        return "0${n.substring(0, 3)} *** ** ${n.substring(8)}"
    }
}
