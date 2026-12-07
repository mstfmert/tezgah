package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.SafetyFlag.ADVANCE_PAYMENT
import io.github.mstfmert.tezgah.shared.SafetyFlag.BANK_DETAILS
import io.github.mstfmert.tezgah.shared.SafetyFlag.CONTACT_INFO
import io.github.mstfmert.tezgah.shared.SafetyFlag.EXTERNAL_LINK
import io.github.mstfmert.tezgah.shared.SafetyFlag.ID_NUMBER
import io.github.mstfmert.tezgah.shared.SafetyFlag.OFF_PLATFORM
import io.github.mstfmert.tezgah.shared.SafetyFlag.PAYMENT_PAGE
import org.junit.Test

class MessageSafetyTest {
    private fun flags(text: String) = MessageSafety.analyze(text)

    @Test
    fun ordinaryMessagesAreClean() {
        assertThat(flags("Merhaba, ürün hâlâ satışta mı? Yarın 14:00'te Kadıköy'de bakabilir miyim?")).isEmpty()
        assertThat(flags("Son fiyat 3.500 TL olur mu?")).isEmpty()
        assertThat(flags("2019 model, 128 GB, 2 yıl kullanıldı")).isEmpty()
    }

    @Test
    fun phoneNumbersAndEmails() {
        assertThat(flags("Numaram 0532 123 45 67")).contains(CONTACT_INFO)
        assertThat(flags("+90 532 123 4567 arayın")).contains(CONTACT_INFO)
        assertThat(flags("5321234567")).contains(CONTACT_INFO)
        assertThat(flags("mail: ali.veli@example.com")).containsExactly(CONTACT_INFO)
    }

    @Test
    fun links() {
        assertThat(flags("Şuradan bak https://bit.ly/abc")).contains(EXTERNAL_LINK)
        assertThat(flags("www.ornek-site.com/ilan")).contains(EXTERNAL_LINK)
        assertThat(flags("guvenliodeme-tezgah.xyz")).contains(EXTERNAL_LINK)
    }

    @Test
    fun ibanAndCardNumbersAreCheckedWithTheirChecksums() {
        assertThat(MessageSafety.isValidIban("TR33 0006 1005 1978 6457 8413 26")).isTrue()
        assertThat(MessageSafety.isValidIban("TR34 0006 1005 1978 6457 8413 26")).isFalse()
        assertThat(flags("IBAN: TR33 0006 1005 1978 6457 8413 26")).contains(BANK_DETAILS)
        assertThat(flags("Kart 4111 1111 1111 1111")).contains(BANK_DETAILS)
        assertThat(flags("Sipariş no 4111 1111 1111 1112")).doesNotContain(BANK_DETAILS)
    }

    @Test
    fun turkishIdNumber() {
        assertThat(MessageSafety.isValidTckn("10000000146")).isTrue()
        assertThat(MessageSafety.isValidTckn("10000000147")).isFalse()
        assertThat(flags("Kimlik no gönderir misiniz")).contains(ID_NUMBER)
        assertThat(flags("10000000146")).contains(ID_NUMBER)
    }

    @Test
    fun commonScamPhrases() {
        assertThat(flags("WhatsApp'tan yazar mısın")).contains(OFF_PLATFORM)
        assertThat(flags("Kapora gönderirseniz ayırırım")).contains(ADVANCE_PAYMENT)
        assertThat(flags("NOTER ÜCRETİ sizden")).contains(ADVANCE_PAYMENT)
        assertThat(flags("Güvenli ödeme linki gönderiyorum, param güvende")).contains(PAYMENT_PAGE)
        assertThat(flags("SMS ile gelen doğrulama kodunu yazar mısın")).contains(PAYMENT_PAGE)
    }

    @Test
    fun senderConfirmsOnlyForPersonalData() {
        assertThat(MessageSafety.needsSenderConfirmation(setOf(CONTACT_INFO))).isTrue()
        assertThat(MessageSafety.needsSenderConfirmation(setOf(BANK_DETAILS))).isTrue()
        assertThat(MessageSafety.needsSenderConfirmation(setOf(EXTERNAL_LINK))).isFalse()
    }
}
