package io.github.mstfmert.tezgah.server.crypto

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Collections
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Master keys, newest first: `k2:<base64>,k1:<base64>`. New data is encrypted with the first key;
 * older keys stay in the list so existing data can still be read. They live in the environment or
 * a secret manager, never in the database, so a database leak alone doesn't expose messages.
 */
class Keyring private constructor(private val keys: List<Pair<String, ByteArray>>) {
    val activeId: String get() = keys.first().first

    fun key(id: String): ByteArray = keys.firstOrNull { it.first == id }?.second
        ?: throw IllegalStateException("Unknown key id $id")

    /** A purpose-specific subkey, so one master key never encrypts two kinds of data directly. */
    fun derive(id: String, purpose: String): ByteArray = Crypto.hmac(key(id), "tezgah:$purpose".toByteArray())

    /** The original key, used for values that must never change, such as the email lookup hash. */
    val rootId: String get() = keys.last().first

    companion object {
        fun parse(value: String): Keyring {
            val keys = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { entry ->
                val (id, material) = entry.split(':', limit = 2).also { require(it.size == 2) { "Key entries look like id:base64" } }
                val bytes = Base64.getDecoder().decode(material)
                require(bytes.size >= 32) { "Key $id must be at least 32 bytes" }
                id to bytes
            }
            require(keys.isNotEmpty()) { "At least one key is required" }
            require(keys.map { it.first }.toSet().size == keys.size) { "Key ids must be unique" }
            return Keyring(keys)
        }

        fun random(): Keyring = parse("k1:" + Base64.getEncoder().encodeToString(Crypto.randomBytes(32)))
    }
}

object Crypto {
    private val random = SecureRandom()
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128

    fun randomBytes(size: Int): ByteArray = ByteArray(size).also { random.nextBytes(it) }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)

    class Sealed(val nonce: ByteArray, val ciphertext: ByteArray)

    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray): Sealed {
        val nonce = randomBytes(NONCE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, 0, 32, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return Sealed(nonce, cipher.doFinal(plaintext))
    }

    /** Throws if the data was changed, or was moved to a different record (the AAD wouldn't match). */
    fun open(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, 0, 32, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)
}

/**
 * Envelope encryption for chat messages. Each conversation gets a random 256-bit data key, stored
 * only in wrapped (encrypted) form. Every message is sealed with AES-256-GCM and bound to its
 * conversation, sequence number and sender, so ciphertext can't be swapped between rows.
 */
class MessageCrypto(private val keyring: Keyring) {
    private val dataKeys = Collections.synchronizedMap(object : LinkedHashMap<UUID, ByteArray>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<UUID, ByteArray>) = size > 2_000
    })

    class WrappedKey(val bytes: ByteArray, val keyId: String)

    fun newConversationKey(conversationId: UUID): WrappedKey {
        val dataKey = Crypto.randomBytes(32)
        val keyId = keyring.activeId
        val sealed = Crypto.seal(keyring.derive(keyId, "wrap"), dataKey, wrapAad(conversationId))
        dataKeys[conversationId] = dataKey
        return WrappedKey(sealed.nonce + sealed.ciphertext, keyId)
    }

    fun encrypt(conversationId: UUID, key: WrappedKey, seq: Long, senderId: UUID, text: String): Crypto.Sealed =
        Crypto.seal(dataKey(conversationId, key), text.toByteArray(Charsets.UTF_8), messageAad(conversationId, seq, senderId))

    fun decrypt(conversationId: UUID, key: WrappedKey, seq: Long, senderId: UUID, nonce: ByteArray, ciphertext: ByteArray): String =
        String(Crypto.open(dataKey(conversationId, key), nonce, ciphertext, messageAad(conversationId, seq, senderId)), Charsets.UTF_8)

    private fun dataKey(conversationId: UUID, key: WrappedKey): ByteArray = dataKeys.getOrPut(conversationId) {
        val nonce = key.bytes.copyOfRange(0, 12)
        val ciphertext = key.bytes.copyOfRange(12, key.bytes.size)
        Crypto.open(keyring.derive(key.keyId, "wrap"), nonce, ciphertext, wrapAad(conversationId))
    }

    private fun wrapAad(conversationId: UUID) = "dek|$conversationId".toByteArray()
    private fun messageAad(conversationId: UUID, seq: Long, senderId: UUID) = "msg|$conversationId|$seq|$senderId".toByteArray()
}

/**
 * Encryption for personal fields such as email. The value is sealed with the active key and the
 * key id is stored in front of it; [lookupHash] gives a stable keyed hash for exact-match lookups.
 */
class FieldCrypto(private val keyring: Keyring) {
    fun encrypt(value: String, context: String): ByteArray {
        val keyId = keyring.activeId
        val sealed = Crypto.seal(keyring.derive(keyId, "field"), value.toByteArray(), context.toByteArray())
        val id = keyId.toByteArray()
        return ByteBuffer.allocate(1 + id.size + sealed.nonce.size + sealed.ciphertext.size)
            .put(id.size.toByte()).put(id).put(sealed.nonce).put(sealed.ciphertext).array()
    }

    fun decrypt(data: ByteArray, context: String): String {
        val idLength = data[0].toInt()
        val keyId = String(data, 1, idLength)
        val nonce = data.copyOfRange(1 + idLength, 13 + idLength)
        val ciphertext = data.copyOfRange(13 + idLength, data.size)
        return String(Crypto.open(keyring.derive(keyId, "field"), nonce, ciphertext, context.toByteArray()))
    }

    fun lookupHash(value: String): ByteArray = Crypto.hmac(keyring.derive(keyring.rootId, "lookup"), value.toByteArray())
}
