package io.github.mstfmert.tezgah.server.jobs

import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Tx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Instant

/**
 * The transactional outbox: side effects are written as rows in the same transaction as the change
 * that causes them, then carried out by [OutboxWorker]. A photo file is never deleted for a listing
 * whose deletion rolled back, and a crash between the two steps can't lose the work.
 */
object Outbox {
    const val MEDIA_DELETE = "media.delete"
    const val PURGE_MESSAGES = "messages.purge"
    const val PUSH_CHAT = "push.chat"

    fun add(tx: Tx, kind: String, payload: JsonObject, now: Long, delayMillis: Long = 0) {
        tx.update(
            "INSERT INTO outbox (kind, payload, available_at, created_at) VALUES (?, CAST(? AS jsonb), ?, ?)",
            kind,
            payload.toString(),
            Instant.ofEpochMilli(now + delayMillis),
            Instant.ofEpochMilli(now),
        )
    }
}

class OutboxWorker(
    private val db: Database,
    private val clock: Clock,
    private val handlers: Map<String, (Tx, JsonObject) -> Unit>,
) {
    private val log = LoggerFactory.getLogger(OutboxWorker::class.java)

    fun start(scope: CoroutineScope, intervalMillis: Long = 2_000): Job = scope.launch {
        while (isActive) {
            runCatching { while (runOnce() > 0) Unit }.onFailure { log.warn("Outbox run failed", it) }
            delay(intervalMillis)
        }
    }

    /**
     * Processes one batch. Rows are claimed with FOR UPDATE SKIP LOCKED, so several server instances
     * can run workers without doing the same job twice. A failing job is retried with backoff.
     */
    fun runOnce(batch: Int = 20): Int = db.blockingTx {
        val now = clock.millis()
        val jobs = query(
            "SELECT id, kind, payload::text AS payload, attempts FROM outbox WHERE available_at <= ? ORDER BY id LIMIT ? FOR UPDATE SKIP LOCKED",
            Instant.ofEpochMilli(now),
            batch,
        ) { Claimed(it.getLong("id"), it.getString("kind"), it.getString("payload"), it.getInt("attempts")) }
        for (job in jobs) {
            val handler = handlers[job.kind]
            // A savepoint per job: one failing job must not abort the transaction for the rest of the batch.
            val savepoint = connection.setSavepoint()
            val result = runCatching {
                val payload = kotlinx.serialization.json.Json.parseToJsonElement(job.payload) as JsonObject
                handler?.invoke(this, payload) ?: error("No handler for ${job.kind}")
            }
            if (result.isFailure) connection.rollback(savepoint) else connection.releaseSavepoint(savepoint)
            if (result.isSuccess) {
                update("DELETE FROM outbox WHERE id = ?", job.id)
            } else {
                log.warn("Outbox job {} ({}) failed, attempt {}", job.id, job.kind, job.attempts + 1, result.exceptionOrNull())
                val backoff = minOf(3_600_000L, 5_000L shl minOf(job.attempts, 10))
                update("UPDATE outbox SET attempts = attempts + 1, available_at = ? WHERE id = ?", Instant.ofEpochMilli(now + backoff), job.id)
            }
        }
        jobs.size
    }

    private class Claimed(val id: Long, val kind: String, val payload: String, val attempts: Int)
}

fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content
