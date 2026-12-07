package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.ReportTarget
import java.time.Instant
import java.util.UUID

/** Blocks and reports. */
class Safety {
    fun block(tx: Tx, blockerId: UUID, blockedId: UUID, now: Long) {
        tx.update("INSERT INTO blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, ?) ON CONFLICT DO NOTHING", blockerId, blockedId, Instant.ofEpochMilli(now))
    }

    fun unblock(tx: Tx, blockerId: UUID, blockedId: UUID) {
        tx.update("DELETE FROM blocks WHERE blocker_id = ? AND blocked_id = ?", blockerId, blockedId)
    }

    /** True if either user blocked the other. */
    fun isBlockedEitherWay(tx: Tx, a: UUID, b: UUID): Boolean =
        tx.exists("SELECT 1 FROM blocks WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?)", a, b, b, a)

    fun blockedIds(tx: Tx, blockerId: UUID): List<UUID> =
        tx.query("SELECT blocked_id FROM blocks WHERE blocker_id = ? ORDER BY created_at DESC", blockerId) { it.uuid("blocked_id") }

    /**
     * Records a report once per reporter and target. Returns how many different people have reported
     * this target, so the caller can hide a listing that crossed the threshold.
     */
    fun report(tx: Tx, reporterId: UUID, target: ReportTarget, targetId: UUID, reason: ReportReason, details: String, now: Long): Int {
        tx.update(
            """
            INSERT INTO reports (id, reporter_id, target_type, target_id, reason, details, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (reporter_id, target_type, target_id) DO NOTHING
            """.trimIndent(),
            Ids.new(now),
            reporterId,
            target,
            targetId,
            reason,
            details.trim(),
            Instant.ofEpochMilli(now),
        )
        return tx.queryOne("SELECT count(DISTINCT reporter_id) FROM reports WHERE target_type = ? AND target_id = ? AND resolved_at IS NULL", target, targetId) {
            it.getInt(1)
        } ?: 0
    }

    fun messageConversation(tx: Tx, messageId: UUID): UUID? =
        tx.queryOne("SELECT conversation_id FROM messages WHERE id = ?", messageId) { it.uuid("conversation_id") }
}

class IdempotencyKeys {
    fun find(tx: Tx, userId: UUID, key: String): UUID? =
        tx.queryOne("SELECT listing_id FROM idempotency_keys WHERE user_id = ? AND key = ?", userId, key) { it.uuid("listing_id") }

    /** Returns false if the key was taken in the meantime by a concurrent request. */
    fun save(tx: Tx, userId: UUID, key: String, listingId: UUID, now: Long): Boolean =
        tx.update(
            "INSERT INTO idempotency_keys (user_id, key, listing_id, created_at) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING",
            userId,
            key,
            listingId,
            Instant.ofEpochMilli(now),
        ) > 0

    fun deleteOlderThan(tx: Tx, cutoff: Long): Int =
        tx.update("DELETE FROM idempotency_keys WHERE created_at < ?", Instant.ofEpochMilli(cutoff))
}
