package io.github.mstfmert.tezgah.server.auth

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.AppConfig
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.crypto.Crypto
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Tx
import io.github.mstfmert.tezgah.server.db.millis
import io.github.mstfmert.tezgah.server.db.uuid
import io.github.mstfmert.tezgah.shared.AuthTokens
import io.github.mstfmert.tezgah.shared.SessionDto
import io.ktor.http.HttpStatusCode
import java.time.Instant
import java.util.Base64
import java.util.UUID

/**
 * Device sessions and rotating refresh tokens.
 *
 * Each refresh returns a new refresh token and retires the old one. If a retired token is ever
 * presented again, someone has a copy of it: the whole session is revoked and that device has to
 * sign in again. Only SHA-256 hashes of tokens are stored.
 */
class Sessions(private val db: Database, private val config: AppConfig, private val tokens: AccessTokens) {

    fun create(tx: Tx, userId: UUID, deviceName: String): AuthTokens {
        val now = config.clock.millis()
        val sessionId = Ids.new(now)
        tx.update(
            "INSERT INTO sessions (id, user_id, device_name, created_at, last_used_at, expires_at) VALUES (?, ?, ?, ?, ?, ?)",
            sessionId,
            userId,
            deviceName.take(60).ifBlank { "Unknown device" },
            Instant.ofEpochMilli(now),
            Instant.ofEpochMilli(now),
            expiry(now),
        )
        return issue(tx, userId, sessionId, now)
    }

    private sealed interface RefreshResult {
        data class Ok(val tokens: AuthTokens, val userId: UUID) : RefreshResult
        data object Invalid : RefreshResult
        data object Reused : RefreshResult
    }

    suspend fun refresh(refreshToken: String): Pair<AuthTokens, UUID> {
        val hash = hashOf(refreshToken)
        val result = db.tx {
            val now = config.clock.millis()
            val row = queryOne(
                """
                SELECT rt.session_id, rt.used_at IS NOT NULL AS used, s.user_id, s.revoked_at IS NOT NULL AS revoked, s.expires_at
                FROM refresh_tokens rt JOIN sessions s ON s.id = rt.session_id
                WHERE rt.token_hash = ? FOR UPDATE OF rt, s
                """.trimIndent(),
                hash,
            ) { rs -> Row(rs.uuid("session_id"), rs.getBoolean("used"), rs.uuid("user_id"), rs.getBoolean("revoked"), rs.millis("expires_at")) }
            when {
                row == null || row.revoked || row.expiresAt < now -> RefreshResult.Invalid

                row.used -> {
                    update("UPDATE sessions SET revoked_at = ? WHERE id = ?", Instant.ofEpochMilli(now), row.sessionId)
                    RefreshResult.Reused
                }

                else -> {
                    update("UPDATE refresh_tokens SET used_at = ? WHERE token_hash = ?", Instant.ofEpochMilli(now), hash)
                    update("UPDATE sessions SET last_used_at = ?, expires_at = ? WHERE id = ?", Instant.ofEpochMilli(now), expiry(now), row.sessionId)
                    RefreshResult.Ok(issue(this, row.userId, row.sessionId, now), row.userId)
                }
            }
        }
        return when (result) {
            is RefreshResult.Ok -> result.tokens to result.userId
            RefreshResult.Invalid -> throw ApiException(HttpStatusCode.Unauthorized, "session_expired", "Please sign in again")
            RefreshResult.Reused -> throw ApiException(HttpStatusCode.Unauthorized, "session_revoked", "This session was ended for your security. Please sign in again")
        }
    }

    suspend fun isActive(sessionId: UUID): Boolean = db.read {
        exists("SELECT 1 FROM sessions WHERE id = ? AND revoked_at IS NULL AND expires_at > ?", sessionId, Instant.ofEpochMilli(config.clock.millis()))
    }

    suspend fun revoke(userId: UUID, sessionId: UUID): Boolean = db.tx {
        update("UPDATE sessions SET revoked_at = ? WHERE id = ? AND user_id = ? AND revoked_at IS NULL", Instant.ofEpochMilli(config.clock.millis()), sessionId, userId) > 0
    }

    suspend fun revokeAll(userId: UUID) = db.tx { revokeAll(this, userId) }

    fun revokeAll(tx: Tx, userId: UUID) {
        tx.update("UPDATE sessions SET revoked_at = ? WHERE user_id = ? AND revoked_at IS NULL", Instant.ofEpochMilli(config.clock.millis()), userId)
    }

    suspend fun list(userId: UUID, currentSessionId: UUID): List<SessionDto> = db.read {
        query(
            "SELECT id, device_name, created_at, last_used_at FROM sessions WHERE user_id = ? AND revoked_at IS NULL AND expires_at > ? ORDER BY last_used_at DESC",
            userId,
            Instant.ofEpochMilli(config.clock.millis()),
        ) { rs ->
            val id = rs.uuid("id")
            SessionDto(id.toString(), rs.getString("device_name"), rs.millis("created_at"), rs.millis("last_used_at"), id == currentSessionId)
        }
    }

    private fun issue(tx: Tx, userId: UUID, sessionId: UUID, now: Long): AuthTokens {
        val refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(Crypto.randomBytes(32))
        tx.update("INSERT INTO refresh_tokens (token_hash, session_id, created_at) VALUES (?, ?, ?)", hashOf(refresh), sessionId, Instant.ofEpochMilli(now))
        val (access, expiresAt) = tokens.issue(userId, sessionId, now)
        return AuthTokens(access, refresh, expiresAt)
    }

    private fun expiry(now: Long) = Instant.ofEpochMilli(now + config.refreshTokenDays * 86_400_000)

    private fun hashOf(token: String) = Crypto.sha256(token.toByteArray())

    private class Row(val sessionId: UUID, val used: Boolean, val userId: UUID, val revoked: Boolean, val expiresAt: Long)
}
