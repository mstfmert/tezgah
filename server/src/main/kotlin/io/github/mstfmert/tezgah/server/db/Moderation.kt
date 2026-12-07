package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.crypto.FieldCrypto
import io.github.mstfmert.tezgah.server.services.ModerationLogDto
import io.github.mstfmert.tezgah.server.services.SuspendedUserDto
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportTarget
import java.time.Instant
import java.util.UUID

/** Report queue, account suspension, takedown notices and the moderation audit trail. */
class Moderation(private val crypto: FieldCrypto) {

    class OpenCase(
        val target: ReportTarget,
        val targetId: UUID,
        val reporters: Int,
        val reasons: Map<ReportReason, Int>,
        val notes: List<String>,
        val firstAt: Long,
        val lastAt: Long,
    )

    class Takedown(
        val id: UUID,
        val name: String,
        val contact: String,
        val contentRef: String,
        val listingId: UUID?,
        val reason: String,
        val details: String,
        val createdAt: Long,
        val resolvedAt: Long?,
    )

    // ---------- Roles and suspension ----------

    /** True for a moderator whose account is live and not suspended. Read on every admin call, so revoking is immediate. */
    fun isModerator(tx: Tx, userId: UUID): Boolean =
        tx.exists("SELECT 1 FROM users WHERE id = ? AND role = 'moderator' AND deleted_at IS NULL AND suspended_at IS NULL", userId)

    /** Makes the account with this email hash a moderator; false if there is no such account. */
    fun grantModerator(tx: Tx, emailHash: ByteArray): Boolean =
        tx.update("UPDATE users SET role = 'moderator' WHERE email_hash = ? AND deleted_at IS NULL", emailHash) > 0

    fun isSuspended(tx: Tx, userId: UUID): Boolean =
        tx.exists("SELECT 1 FROM users WHERE id = ? AND suspended_at IS NOT NULL", userId)

    /** Suspends a regular account. Moderators can't suspend each other from the panel. */
    fun suspend(tx: Tx, userId: UUID, reason: String, now: Long): Boolean = tx.update(
        "UPDATE users SET suspended_at = ?, suspension_reason = ? WHERE id = ? AND role = 'user' AND suspended_at IS NULL AND deleted_at IS NULL",
        Instant.ofEpochMilli(now),
        reason,
        userId,
    ) > 0

    fun unsuspend(tx: Tx, userId: UUID): Boolean =
        tx.update("UPDATE users SET suspended_at = NULL, suspension_reason = NULL WHERE id = ? AND suspended_at IS NOT NULL", userId) > 0

    fun suspendedUsers(tx: Tx, limit: Int): List<SuspendedUserDto> = tx.query(
        """
        SELECT id, display_name, suspended_at, coalesce(suspension_reason, '') AS reason FROM users
        WHERE suspended_at IS NOT NULL AND deleted_at IS NULL ORDER BY suspended_at DESC LIMIT ?
        """.trimIndent(),
        limit,
    ) { SuspendedUserDto(it.uuid("id").toString(), it.getString("display_name"), it.millis("suspended_at"), it.getString("reason")) }

    // ---------- Reports ----------

    /** Open reports grouped by what they are about, the most reported and oldest first. */
    fun openCases(tx: Tx, limit: Int): List<OpenCase> = tx.query(
        """
        SELECT target_type, target_id, count(DISTINCT reporter_id) AS reporters, array_agg(reason) AS reasons,
               coalesce(array_agg(details ORDER BY created_at DESC) FILTER (WHERE details <> ''), '{}') AS notes,
               min(created_at) AS first_at, max(created_at) AS last_at
        FROM reports WHERE resolved_at IS NULL
        GROUP BY target_type, target_id
        ORDER BY count(DISTINCT reporter_id) DESC, min(created_at)
        LIMIT ?
        """.trimIndent(),
        limit,
    ) { rs ->
        OpenCase(
            target = ReportTarget.valueOf(rs.getString("target_type")),
            targetId = rs.uuid("target_id"),
            reporters = rs.getInt("reporters"),
            reasons = rs.stringArray("reasons").mapNotNull { name -> ReportReason.entries.firstOrNull { it.name == name } }
                .groupingBy { it }.eachCount(),
            notes = rs.stringArray("notes").take(5),
            firstAt = rs.millis("first_at"),
            lastAt = rs.millis("last_at"),
        )
    }

    fun hasOpenReports(tx: Tx, target: ReportTarget, targetId: UUID): Boolean =
        tx.exists("SELECT 1 FROM reports WHERE target_type = ? AND target_id = ? AND resolved_at IS NULL", target, targetId)

    /** Closes every open report about the target; returns how many were closed. */
    fun resolveReports(tx: Tx, target: ReportTarget, targetId: UUID, resolution: String, moderatorId: UUID, now: Long): Int = tx.update(
        "UPDATE reports SET resolved_at = ?, resolution = ?, resolved_by = ? WHERE target_type = ? AND target_id = ? AND resolved_at IS NULL",
        Instant.ofEpochMilli(now),
        resolution,
        moderatorId,
        target,
        targetId,
    )

    // ---------- Takedown notices (Law 5651) ----------

    fun createTakedown(
        tx: Tx,
        name: String,
        contact: String,
        contentRef: String,
        listingId: UUID?,
        reason: String,
        details: String,
        now: Long,
    ): UUID {
        val id = Ids.new(now)
        tx.update(
            """
            INSERT INTO takedown_requests (id, name_enc, contact_enc, content_ref, listing_id, reason, details, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent(),
            id, crypto.encrypt(name, "takedown_name|$id"), crypto.encrypt(contact, "takedown_contact|$id"),
            contentRef, listingId, reason, details, Instant.ofEpochMilli(now),
        )
        return id
    }

    fun openTakedowns(tx: Tx, limit: Int): List<Takedown> =
        tx.query("$TAKEDOWN_SELECT WHERE resolved_at IS NULL ORDER BY created_at LIMIT ?", limit) { it.toTakedown() }

    fun takedown(tx: Tx, id: UUID, forUpdate: Boolean = false): Takedown? =
        tx.queryOne("$TAKEDOWN_SELECT WHERE id = ?${if (forUpdate) " FOR UPDATE" else ""}", id) { it.toTakedown() }

    fun resolveTakedown(tx: Tx, id: UUID, resolution: String, moderatorId: UUID, note: String, now: Long): Boolean = tx.update(
        "UPDATE takedown_requests SET resolved_at = ?, resolution = ?, resolved_by = ?, note = ? WHERE id = ? AND resolved_at IS NULL",
        Instant.ofEpochMilli(now),
        resolution,
        moderatorId,
        note,
        id,
    ) > 0

    private fun java.sql.ResultSet.toTakedown(): Takedown {
        val id = uuid("id")
        return Takedown(
            id = id,
            name = crypto.decrypt(getBytes("name_enc"), "takedown_name|$id"),
            contact = crypto.decrypt(getBytes("contact_enc"), "takedown_contact|$id"),
            contentRef = getString("content_ref"),
            listingId = uuidOrNull("listing_id"),
            reason = getString("reason"),
            details = getString("details"),
            createdAt = millis("created_at"),
            resolvedAt = millisOrNull("resolved_at"),
        )
    }

    // ---------- Audit trail ----------

    fun log(tx: Tx, moderatorId: UUID, action: String, targetType: String, targetId: UUID, note: String, now: Long) {
        tx.update(
            "INSERT INTO moderation_log (id, moderator_id, action, target_type, target_id, note, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            Ids.new(now),
            moderatorId,
            action,
            targetType,
            targetId,
            note,
            Instant.ofEpochMilli(now),
        )
    }

    fun recentLog(tx: Tx, limit: Int): List<ModerationLogDto> = tx.query(
        """
        SELECT l.id, coalesce(u.display_name, '') AS moderator, l.action, l.target_type, l.target_id, l.note, l.created_at
        FROM moderation_log l LEFT JOIN users u ON u.id = l.moderator_id
        ORDER BY l.created_at DESC LIMIT ?
        """.trimIndent(),
        limit,
    ) { rs ->
        ModerationLogDto(
            id = rs.uuid("id").toString(),
            moderator = rs.getString("moderator"),
            action = rs.getString("action"),
            targetType = rs.getString("target_type"),
            targetId = rs.uuid("target_id").toString(),
            note = rs.getString("note"),
            createdAt = rs.millis("created_at"),
        )
    }

    private companion object {
        const val TAKEDOWN_SELECT =
            "SELECT id, name_enc, contact_enc, content_ref, listing_id, reason, details, created_at, resolved_at FROM takedown_requests"
    }
}
