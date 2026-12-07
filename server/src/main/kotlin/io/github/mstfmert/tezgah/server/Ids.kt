package io.github.mstfmert.tezgah.server

import java.security.SecureRandom
import java.util.UUID

/**
 * UUIDv7 (RFC 9562): 48 bits of millisecond time followed by random bits. IDs can't be guessed or
 * counted like 1, 2, 3, but they still sort by creation time, which keeps B-tree indexes compact.
 */
object Ids {
    private val random = SecureRandom()

    fun new(now: Long = System.currentTimeMillis()): UUID {
        val bytes = ByteArray(16).also { random.nextBytes(it) }
        for (i in 0 until 6) bytes[i] = (now ushr (40 - 8 * i)).toByte()
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x70).toByte() // version 7
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte() // IETF variant
        var msb = 0L
        var lsb = 0L
        for (i in 0 until 8) msb = (msb shl 8) or (bytes[i].toLong() and 0xFF)
        for (i in 8 until 16) lsb = (lsb shl 8) or (bytes[i].toLong() and 0xFF)
        return UUID(msb, lsb)
    }

    /** Parses a client-supplied id; null for anything that isn't a well-formed UUID. */
    fun parse(value: String?): UUID? {
        if (value == null || value.length != 36) return null
        return runCatching { UUID.fromString(value) }.getOrNull()?.takeIf { it.toString() == value.lowercase() }
    }
}
