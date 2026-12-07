package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class PhoneNumbersTest {

    @Test
    fun acceptsTheWaysPeopleWriteAMobileNumber() {
        listOf("05321234567", "0532 123 45 67", "+90 (532) 123-45-67", "5321234567", "905321234567", "00905321234567", " 0532.123.45.67 ")
            .forEach { assertWithMessage(it).that(PhoneNumbers.normalize(it)).isEqualTo("+905321234567") }
    }

    @Test
    fun refusesLandlinesForeignNumbersAndJunk() {
        listOf("02161234567", "+4915112345678", "053212345", "053212345678", "0532abc4567", "", "+90+5321234567", "1234567890")
            .forEach { assertWithMessage(it).that(PhoneNumbers.normalize(it)).isNull() }
    }

    @Test
    fun formatsAndMasks() {
        assertThat(PhoneNumbers.format("+905321234567")).isEqualTo("0532 123 45 67")
        assertThat(PhoneNumbers.mask("+905321234567")).isEqualTo("0532 *** ** 67")
    }
}

class MessageLinksTest {
    @Test
    fun findsLinksButNotEmails() {
        val text = "Ödeme için https://guvenli-odeme.xyz/p?id=1 adresine gir, sorun olursa ali@mail.com yaz"
        val links = MessageSafety.links(text).map { text.substring(it) }
        assertThat(links).containsExactly("https://guvenli-odeme.xyz/p?id=1")
        assertThat(MessageSafety.hostOf(links.single())).isEqualTo("guvenli-odeme.xyz")
        assertThat(MessageSafety.hostOf("www.Ornek.com.tr/ilan")).isEqualTo("ornek.com.tr")
    }

    @Test
    fun integrityHashIsTheSameForEveryWayOfWritingTheNumber() {
        val hash = IntegrityRequest.phoneCode("0532 123 45 67")
        assertThat(IntegrityRequest.phoneCode("+90 (532) 123-45-67")).isEqualTo(hash)
        assertThat(IntegrityRequest.phoneCode("05321234568")).isNotEqualTo(hash)
        assertThat(hash).matches("[0-9a-f]{64}")
    }
}
