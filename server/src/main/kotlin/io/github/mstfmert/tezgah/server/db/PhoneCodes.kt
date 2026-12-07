package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.Ids
import java.time.Instant
import java.util.UUID

/** One-time SMS codes. Rows keep only a keyed hash of the code, never the code itself. */
class PhoneCodes {

    enum class Purpose(val value: String) { VERIFY("verify"), LOGIN("login") }

    class Pending(val id: UUID, val userId: UUID?, val codeHash: ByteArray, val attempts: Int, val expiresAt: Long)

    /** Codes sent to this number since [sinceMillis], whatever their purpose; newest first. */
    fun sentSince(tx: Tx, phoneHash: ByteArray, sinceMillis: Long): List<Long> =
        tx.query("SELECT created_at FROM phone_codes WHERE phone_hash = ? AND created_at > ? ORDER BY created_at DESC", phoneHash, Instant.ofEpochMilli(sinceMillis)) {
            it.millis("created_at")
        }

    /** Stores a new code and retires any earlier unused one for the same number and purpose. */
    fun create(tx: Tx, id: UUID, purpose: Purpose, phoneHash: ByteArray, userId: UUID?, codeHash: ByteArray, now: Long, expiresAt: Long) {
        tx.update(
            "UPDATE phone_codes SET used_at = ? WHERE phone_hash = ? AND purpose = ? AND used_at IS NULL",
            Instant.ofEpochMilli(now),
            phoneHash,
            purpose.value,
        )
        tx.update(
            "INSERT INTO phone_codes (id, purpose, phone_hash, user_id, code_hash, created_at, expires_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            id,
            purpose.value,
            phoneHash,
            userId,
            codeHash,
            Instant.ofEpochMilli(now),
            Instant.ofEpochMilli(expiresAt),
        )
    }

    /** The live code for this number and purpose, locked for the rest of the transaction. */
    fun pending(tx: Tx, purpose: Purpose, phoneHash: ByteArray): Pending? = tx.queryOne(
        """
        SELECT id, user_id, code_hash, attempts, expires_at FROM phone_codes
        WHERE phone_hash = ? AND purpose = ? AND used_at IS NULL
        ORDER BY created_at DESC LIMIT 1 FOR UPDATE
        """.trimIndent(),
        phoneHash,
        purpose.value,
    ) { Pending(it.uuid("id"), it.uuidOrNull("user_id"), it.getBytes("code_hash"), it.getInt("attempts"), it.millis("expires_at")) }

    fun recordFailure(tx: Tx, id: UUID) {
        tx.update("UPDATE phone_codes SET attempts = attempts + 1 WHERE id = ?", id)
    }

    fun markUsed(tx: Tx, id: UUID, now: Long) {
        tx.update("UPDATE phone_codes SET used_at = ? WHERE id = ?", Instant.ofEpochMilli(now), id)
    }

    /** Old rows are only needed for the hourly limit; a day is plenty. */
    fun purgeBefore(tx: Tx, millis: Long): Int =
        tx.update("DELETE FROM phone_codes WHERE created_at < ?", Instant.ofEpochMilli(millis))

    companion object {
        fun newId(now: Long): UUID = Ids.new(now)
    }
}
