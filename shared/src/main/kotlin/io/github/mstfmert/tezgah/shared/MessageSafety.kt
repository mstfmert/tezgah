package io.github.mstfmert.tezgah.shared

/**
 * Finds risk signals in a chat message. Runs on both ends: the app warns the sender before a
 * phone number or IBAN goes out, and the server stores the flags so the recipient sees a warning
 * that the sender can't remove.
 *
 * The patterns target the scams that dominate Turkish classifieds: fake "secure payment" links,
 * deposits (kapora), moving the conversation to WhatsApp, and requests for card or ID numbers.
 * Numbers are checked with their real checksums (IBAN mod 97, Luhn, TCKN) to keep false alarms low.
 */
object MessageSafety {
    private val url = Regex("""(?i)\b((https?://|www\.)\S+|[a-z0-9-]+\.(com|net|org|info|xyz|site|online|shop|link|click|top|me|io|co|app|tr)(\.tr)?(/\S*)?)\b""")
    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val ibanCandidate = Regex("""(?i)\bTR\s?\d{2}(?:\s?[0-9A-Z]){22}\b""")
    private val digitRun = Regex("""(?:\d[\s.-]?){9,19}\d""")

    private val offPlatform = listOf(
        "whatsapp", "watsap", "wp den", "wpden", "wp dan", "wpdan", "whatsaptan", "telegram", "instagram", "insta dan",
        "dmden", "dm den", "signal", "numarami", "numaranizi", "numarani ver", "numara ver", "beni ara", "arayin",
    )
    private val advancePayment = listOf(
        "kapora", "on odeme", "onodeme", "pesin odeme", "noter ucreti", "noter masrafi", "kargo ucretini once",
        "sigorta ucreti", "rezervasyon ucreti", "depozito", "avans",
    )
    private val paymentPage = listOf(
        "guvenli odeme", "param guvende", "odeme linki", "odeme sayfasi", "odeme baglantisi", "link gonder",
        "linke tikla", "linkten", "kart bilgileri", "kart bilgilerini", "kart numarasi", "kart numaranizi",
        "cvv", "son kullanma", "sms kodu", "dogrulama kodu", "onay kodu", "3d secure",
    )
    private val bankWords = listOf("iban", "hesap numarasi", "hesap no", "havale", "eft yap", "fast ile")

    fun analyze(text: String): Set<SafetyFlag> {
        if (text.isBlank()) return emptySet()
        val folded = TurkishText.fold(text)
        val flags = mutableSetOf<SafetyFlag>()

        val emails = email.findAll(text).map { it.value }.toList()
        if (emails.isNotEmpty()) flags += SafetyFlag.CONTACT_INFO
        val withoutEmails = emails.fold(text) { acc, e -> acc.replace(e, " ") }
        if (url.containsMatchIn(withoutEmails)) flags += SafetyFlag.EXTERNAL_LINK

        if (ibanCandidate.findAll(text).any { isValidIban(it.value) } || bankWords.any { it in folded }) {
            flags += SafetyFlag.BANK_DETAILS
        }
        for (match in digitRun.findAll(text)) {
            val digits = match.value.filter { it.isDigit() }
            when {
                isPhoneNumber(digits) -> flags += SafetyFlag.CONTACT_INFO
                digits.length in 13..19 && isLuhnValid(digits) -> flags += SafetyFlag.BANK_DETAILS
                digits.length == 11 && isValidTckn(digits) -> flags += SafetyFlag.ID_NUMBER
            }
        }
        if (offPlatform.any { containsWord(folded, it) }) flags += SafetyFlag.OFF_PLATFORM
        if (advancePayment.any { containsWord(folded, it) }) flags += SafetyFlag.ADVANCE_PAYMENT
        if (paymentPage.any { containsWord(folded, it) }) flags += SafetyFlag.PAYMENT_PAGE
        if (Regex("""\b(tc|tckn|kimlik no|kimlik numarasi)\b""").containsMatchIn(folded)) flags += SafetyFlag.ID_NUMBER
        return flags
    }

    /** Where the web addresses are in [text], for showing them as links that warn before opening. */
    fun links(text: String): List<IntRange> {
        val emails = email.findAll(text).map { it.range }.toList()
        return url.findAll(text).map { it.range }.filter { r -> emails.none { e -> r.first in e } }.toList()
    }

    /** The host of a link, as people should read it before trusting it: `https://Odeme-Tezgah.xyz/a` → `odeme-tezgah.xyz`. */
    fun hostOf(link: String): String =
        link.substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').lowercase().removePrefix("www.")

    /** True for flags the sender should confirm before the message goes out. */
    fun needsSenderConfirmation(flags: Set<SafetyFlag>): Boolean =
        flags.any { it == SafetyFlag.BANK_DETAILS || it == SafetyFlag.ID_NUMBER || it == SafetyFlag.CONTACT_INFO }

    private fun containsWord(text: String, phrase: String): Boolean {
        var from = 0
        while (true) {
            val index = text.indexOf(phrase, from)
            if (index < 0) return false
            val before = if (index == 0) ' ' else text[index - 1]
            if (!before.isLetterOrDigit()) return true
            from = index + 1
        }
    }

    /** Turkish mobile and landline numbers: 5XX XXX XX XX with an optional 0 or 90 prefix. */
    internal fun isPhoneNumber(digits: String): Boolean {
        val national = when {
            digits.length == 12 && digits.startsWith("90") -> digits.substring(2)
            digits.length == 11 && digits.startsWith("0") -> digits.substring(1)
            digits.length == 10 -> digits
            else -> return false
        }
        return national[0] in "2345" && national[0] != '0'
    }

    internal fun isValidIban(raw: String): Boolean {
        val iban = raw.filter { !it.isWhitespace() }.uppercase()
        if (iban.length != 26 || !iban.startsWith("TR")) return false
        val rearranged = iban.substring(4) + iban.substring(0, 4)
        var remainder = 0
        for (ch in rearranged) {
            val value = when {
                ch.isDigit() -> ch - '0'
                ch in 'A'..'Z' -> ch - 'A' + 10
                else -> return false
            }
            remainder = if (value >= 10) (remainder * 100 + value) % 97 else (remainder * 10 + value) % 97
        }
        return remainder == 1
    }

    internal fun isLuhnValid(digits: String): Boolean {
        var sum = 0
        var double = false
        for (i in digits.indices.reversed()) {
            var d = digits[i] - '0'
            if (double) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            double = !double
        }
        return sum % 10 == 0
    }

    /** Turkish ID number: 11 digits, no leading zero, two check digits. */
    internal fun isValidTckn(digits: String): Boolean {
        if (digits.length != 11 || digits[0] == '0' || !digits.all { it.isDigit() }) return false
        val d = digits.map { it - '0' }
        val odd = d[0] + d[2] + d[4] + d[6] + d[8]
        val even = d[1] + d[3] + d[5] + d[7]
        val tenth = ((odd * 7 - even) % 10 + 10) % 10
        val eleventh = (d.take(10).sum()) % 10
        return d[9] == tenth && d[10] == eleventh
    }
}
