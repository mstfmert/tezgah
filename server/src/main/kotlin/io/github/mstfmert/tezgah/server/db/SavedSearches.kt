package io.github.mstfmert.tezgah.server.db

import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.shared.TezgahJson
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.time.Instant
import java.util.UUID

class SavedSearchRow(val id: UUID, val parameters: Map<String, String>, val createdAt: Long, val seenAt: Long)

/** A user's saved searches. The query is stored as its URL parameters, the same form the feed reads. */
class SavedSearches {
    private val serializer = MapSerializer(String.serializer(), String.serializer())

    fun list(tx: Tx, userId: UUID): List<SavedSearchRow> = tx.query(
        "SELECT id, query::text AS q, created_at, seen_at FROM saved_searches WHERE user_id = ? ORDER BY created_at DESC",
        userId,
    ) { rs -> SavedSearchRow(rs.uuid("id"), TezgahJson.decodeFromString(serializer, rs.getString("q")), rs.millis("created_at"), rs.millis("seen_at")) }

    fun count(tx: Tx, userId: UUID): Int =
        tx.queryOne("SELECT count(*) FROM saved_searches WHERE user_id = ?", userId) { it.getInt(1) } ?: 0

    /** Saves the search, or returns the id of the same one saved before. */
    fun save(tx: Tx, userId: UUID, parameters: Map<String, String>, key: String, now: Long): UUID {
        tx.queryOne("SELECT id FROM saved_searches WHERE user_id = ? AND query_key = ?", userId, key) { it.uuid("id") }?.let { return it }
        val id = Ids.new(now)
        tx.update(
            "INSERT INTO saved_searches (id, user_id, query, query_key, created_at, seen_at) VALUES (?, ?, CAST(? AS jsonb), ?, ?, ?)",
            id,
            userId,
            TezgahJson.encodeToString(serializer, parameters),
            key,
            Instant.ofEpochMilli(now),
            Instant.ofEpochMilli(now),
        )
        return id
    }

    fun markSeen(tx: Tx, userId: UUID, id: UUID, now: Long): Boolean =
        tx.update("UPDATE saved_searches SET seen_at = ? WHERE id = ? AND user_id = ?", Instant.ofEpochMilli(now), id, userId) > 0

    fun delete(tx: Tx, userId: UUID, id: UUID): Boolean =
        tx.update("DELETE FROM saved_searches WHERE id = ? AND user_id = ?", id, userId) > 0
}
