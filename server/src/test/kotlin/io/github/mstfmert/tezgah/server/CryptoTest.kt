package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.server.crypto.Crypto
import io.github.mstfmert.tezgah.server.crypto.FieldCrypto
import io.github.mstfmert.tezgah.server.crypto.Keyring
import io.github.mstfmert.tezgah.server.crypto.MessageCrypto
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Base64
import java.util.UUID

class CryptoTest {
    private val k1 = "k1:" + Base64.getEncoder().encodeToString(ByteArray(32) { 1 })
    private val k2 = "k2:" + Base64.getEncoder().encodeToString(ByteArray(32) { 2 })

    @Test
    fun `messages round-trip and are bound to their conversation, position and sender`() {
        val crypto = MessageCrypto(Keyring.parse(k1))
        val conversation = UUID.randomUUID()
        val sender = UUID.randomUUID()
        val key = crypto.newConversationKey(conversation)
        val sealed = crypto.encrypt(conversation, key, 5, sender, "Merhaba 👋")
        assertThat(crypto.decrypt(conversation, key, 5, sender, sealed.nonce, sealed.ciphertext)).isEqualTo("Merhaba 👋")

        // A fresh instance (no cached keys) must fail when the ciphertext is moved to another row.
        val fresh = MessageCrypto(Keyring.parse(k1))
        assertThrows(Exception::class.java) { fresh.decrypt(conversation, key, 6, sender, sealed.nonce, sealed.ciphertext) }
        assertThrows(Exception::class.java) { fresh.decrypt(conversation, key, 5, UUID.randomUUID(), sealed.nonce, sealed.ciphertext) }
        assertThrows(Exception::class.java) { fresh.decrypt(UUID.randomUUID(), key, 5, sender, sealed.nonce, sealed.ciphertext) }
    }

    @Test
    fun `old data stays readable after a key rotation`() {
        val conversation = UUID.randomUUID()
        val sender = UUID.randomUUID()
        val before = MessageCrypto(Keyring.parse(k1))
        val oldKey = before.newConversationKey(conversation)
        val sealed = before.encrypt(conversation, oldKey, 1, sender, "eski")
        val oldEmail = FieldCrypto(Keyring.parse(k1)).encrypt("a@b.co", "ctx")

        val rotated = Keyring.parse("$k2,$k1")
        assertThat(MessageCrypto(rotated).decrypt(conversation, oldKey, 1, sender, sealed.nonce, sealed.ciphertext)).isEqualTo("eski")
        assertThat(MessageCrypto(rotated).newConversationKey(UUID.randomUUID()).keyId).isEqualTo("k2")
        assertThat(FieldCrypto(rotated).decrypt(oldEmail, "ctx")).isEqualTo("a@b.co")
        // Lookup hashes don't change with rotation, so existing accounts can still sign in.
        assertThat(FieldCrypto(rotated).lookupHash("a@b.co")).isEqualTo(FieldCrypto(Keyring.parse(k1)).lookupHash("a@b.co"))
    }

    @Test
    fun `keyring rejects weak or duplicate keys`() {
        assertThrows(IllegalArgumentException::class.java) { Keyring.parse("k1:" + Base64.getEncoder().encodeToString(ByteArray(16))) }
        assertThrows(IllegalArgumentException::class.java) { Keyring.parse("$k1,$k1") }
        assertThrows(IllegalArgumentException::class.java) { Keyring.parse("") }
    }

    @Test
    fun `uuid v7 ids are time ordered and well formed`() {
        val a = Ids.new(1_000)
        val b = Ids.new(2_000)
        assertThat(a.version()).isEqualTo(7)
        assertThat(a.variant()).isEqualTo(2)
        assertThat(a.toString() < b.toString()).isTrue()
        assertThat(Ids.parse(a.toString())).isEqualTo(a)
        assertThat(Ids.parse(a.toString().uppercase())).isEqualTo(a)
        assertThat(Ids.parse("1")).isNull()
        assertThat(Crypto.constantTimeEquals(byteArrayOf(1), byteArrayOf(1))).isTrue()
    }
}
