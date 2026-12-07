package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.crypto.Crypto
import io.github.mstfmert.tezgah.server.crypto.FieldCrypto
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.UserDto
import java.sql.ResultSet
import java.time.Instant
import java.util.Locale
import java.util.UUID

class Users(private val crypto: FieldCrypto) {

    class LoginRow(val id: UUID, val passwordHash: String, val suspended: Boolean)

    fun normalizeEmail(email: String): String = email.trim().lowercase(Locale.ROOT)

    fun emailHash(email: String): ByteArray = crypto.lookupHash(normalizeEmail(email))

    /** Creates an account; null when the email is already registered. */
    fun create(
        tx: Tx,
        email: String,
        passwordHash: String,
        displayName: String,
        marketingConsent: Boolean,
        privacyVersion: String,
        now: Long,
    ): UUID? {
        val id = Ids.new(now)
        val normalized = normalizeEmail(email)
        return tx.queryOne(
            """
            INSERT INTO users (id, email_hash, email_enc, password_hash, display_name, marketing_consent, privacy_version, privacy_accepted_at, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (email_hash) DO NOTHING RETURNING id
            """.trimIndent(),
            id, crypto.lookupHash(normalized), crypto.encrypt(normalized, "email|$id"), passwordHash, displayName.trim(),
            marketingConsent, privacyVersion, Instant.ofEpochMilli(now), Instant.ofEpochMilli(now),
        ) { it.uuid("id") }
    }

    fun findForLogin(tx: Tx, email: String): LoginRow? =
        tx.queryOne("SELECT id, password_hash, suspended_at IS NOT NULL AS suspended FROM users WHERE email_hash = ? AND deleted_at IS NULL", emailHash(email)) {
            LoginRow(it.uuid("id"), it.getString("password_hash"), it.getBoolean("suspended"))
        }

    fun passwordHash(tx: Tx, id: UUID): String? =
        tx.queryOne("SELECT password_hash FROM users WHERE id = ? AND deleted_at IS NULL", id) { it.getString("password_hash") }

    fun publicUser(tx: Tx, id: UUID): UserDto? =
        tx.queryOne("SELECT id, display_name, created_at, phone_verified_at IS NOT NULL AS phone_verified FROM users WHERE id = ?", id) { it.toUserDto() }

    fun me(tx: Tx, id: UUID): MeDto? =
        tx.queryOne("SELECT id, email_enc, phone_enc, display_name, created_at, marketing_consent FROM users WHERE id = ? AND deleted_at IS NULL", id) { rs ->
            MeDto(
                id = id.toString(),
                displayName = rs.getString("display_name"),
                email = crypto.decrypt(rs.getBytes("email_enc"), "email|$id"),
                memberSince = rs.millis("created_at"),
                marketingConsent = rs.getBoolean("marketing_consent"),
                phone = rs.getBytes("phone_enc")?.let { crypto.decrypt(it, "phone|$id") },
            )
        }

    fun createdAt(tx: Tx, id: UUID): Long? =
        tx.queryOne("SELECT created_at FROM users WHERE id = ? AND deleted_at IS NULL", id) { it.millis("created_at") }

    fun update(tx: Tx, id: UUID, displayName: String?, marketingConsent: Boolean?) {
        displayName?.let { tx.update("UPDATE users SET display_name = ? WHERE id = ?", it.trim(), id) }
        marketingConsent?.let { tx.update("UPDATE users SET marketing_consent = ? WHERE id = ?", it, id) }
    }

    /**
     * Removes personal data but keeps the row, so conversations the other person still sees stay
     * consistent ("Deleted account"). The email hash is replaced with random bytes, freeing the
     * address for a new account and making the old one impossible to sign in to.
     */
    fun anonymize(tx: Tx, id: UUID, now: Long) {
        tx.update("DELETE FROM push_tokens WHERE user_id = ?", id)
        tx.update(
            """
            UPDATE users SET email_hash = ?, email_enc = ?, password_hash = '', display_name = ?, marketing_consent = false,
                phone_hash = NULL, phone_enc = NULL, phone_verified_at = NULL, deleted_at = ?
            WHERE id = ?
            """.trimIndent(),
            Crypto.randomBytes(32),
            ByteArray(0),
            DELETED_NAME,
            Instant.ofEpochMilli(now),
            id,
        )
    }

    fun phoneHash(phone: String): ByteArray = crypto.lookupHash("phone|$phone")

    /** The live account that verified this number, if any. */
    fun findByPhone(tx: Tx, phone: String): UUID? =
        tx.queryOne("SELECT id FROM users WHERE phone_hash = ? AND deleted_at IS NULL", phoneHash(phone)) { it.uuid("id") }

    /** Records a number confirmed by SMS; false when another account took it first. */
    fun setPhone(tx: Tx, id: UUID, phone: String, now: Long): Boolean = tx.update(
        """
        UPDATE users SET phone_hash = ?, phone_enc = ?, phone_verified_at = ?
        WHERE id = ? AND NOT EXISTS (SELECT 1 FROM users o WHERE o.phone_hash = ? AND o.id <> ?)
        """.trimIndent(),
        phoneHash(phone),
        crypto.encrypt(phone, "phone|$id"),
        Instant.ofEpochMilli(now),
        id,
        phoneHash(phone),
        id,
    ) == 1

    fun clearPhone(tx: Tx, id: UUID) {
        tx.update("UPDATE users SET phone_hash = NULL, phone_enc = NULL, phone_verified_at = NULL WHERE id = ?", id)
    }

    /** Suspended by a moderator: can't sign in until the suspension is lifted. */
    fun isSuspended(tx: Tx, id: UUID): Boolean = tx.exists("SELECT 1 FROM users WHERE id = ? AND suspended_at IS NOT NULL", id)

    fun count(tx: Tx): Long = tx.queryOne("SELECT count(*) FROM users") { it.getLong(1) } ?: 0

    companion object {
        const val DELETED_NAME = "Silinmiş hesap"
    }
}

fun ResultSet.toUserDto(prefix: String = ""): UserDto = UserDto(
    id = uuid("${prefix}id").toString(),
    displayName = getString("${prefix}display_name"),
    memberSince = millis("${prefix}created_at"),
    phoneVerified = getBoolean("${prefix}phone_verified"),
)
