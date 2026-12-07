package io.github.mstfmert.tezgah.server.push

import io.github.mstfmert.tezgah.server.chat.ChatHub
import io.github.mstfmert.tezgah.server.db.Chats
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.Tx
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.server.jobs.Outbox
import io.github.mstfmert.tezgah.server.jobs.string
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * A notification for one device. It never carries message text: Google's servers and the lock
 * screen see who wrote and about which listing, not what was said.
 */
data class PushMessage(
    val title: String,
    val body: String,
    /** Notifications with the same tag replace each other, so a burst of messages shows once. */
    val tag: String,
    val data: Map<String, String>,
)

sealed interface PushResult {
    data object Sent : PushResult

    /** The app was uninstalled or the token rotated: forget the token. */
    data object Unregistered : PushResult
    data class Failed(val reason: String) : PushResult
}

fun interface PushSender {
    fun send(token: String, message: PushMessage): PushResult
}

/** Used when no Firebase project is configured (local development): logs instead of sending. */
class LogPushSender : PushSender {
    private val log = LoggerFactory.getLogger(LogPushSender::class.java)
    override fun send(token: String, message: PushMessage): PushResult {
        log.info("Push to {}…: {} / {}", token.take(8), message.title, message.body)
        return PushResult.Sent
    }
}

/** Device tokens, each tied to the session that registered it. */
class PushTokens {
    fun register(tx: Tx, token: String, userId: UUID, sessionId: UUID, now: Long) {
        // A token moves with the device: if another account signs in on it, the token follows.
        tx.update(
            """
            INSERT INTO push_tokens (token, user_id, session_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (token) DO UPDATE SET user_id = EXCLUDED.user_id, session_id = EXCLUDED.session_id, updated_at = EXCLUDED.updated_at
            """.trimIndent(),
            token,
            userId,
            sessionId,
            Instant.ofEpochMilli(now),
            Instant.ofEpochMilli(now),
        )
    }

    fun unregisterSession(tx: Tx, sessionId: UUID) {
        tx.update("DELETE FROM push_tokens WHERE session_id = ?", sessionId)
    }

    fun delete(tx: Tx, token: String) {
        tx.update("DELETE FROM push_tokens WHERE token = ?", token)
    }

    /** Tokens of the user's devices that are still signed in. */
    fun active(tx: Tx, userId: UUID, now: Long): List<String> = tx.query(
        """
        SELECT t.token FROM push_tokens t JOIN sessions s ON s.id = t.session_id
        WHERE t.user_id = ? AND s.revoked_at IS NULL AND s.expires_at > ?
        """.trimIndent(),
        userId,
        Instant.ofEpochMilli(now),
    ) { it.getString("token") }
}

/**
 * Queues a "new message" notification in the same transaction as the message, so a rolled-back
 * message never notifies. Someone with the app open (a live WebSocket) gets the message there and
 * no notification; one pending notification per conversation is enough.
 */
class PushNotifier(private val hub: ChatHub) {
    fun queue(tx: Tx, recipientId: UUID, conversationId: UUID, senderId: UUID, now: Long) {
        if (hub.connectedSessions(recipientId) > 0) return
        val pending = tx.exists(
            "SELECT 1 FROM outbox WHERE kind = ? AND payload->>'userId' = ? AND payload->>'conversationId' = ?",
            Outbox.PUSH_CHAT,
            recipientId.toString(),
            conversationId.toString(),
        )
        if (pending) return
        Outbox.add(
            tx,
            Outbox.PUSH_CHAT,
            buildJsonObject {
                put("userId", recipientId.toString())
                put("conversationId", conversationId.toString())
                put("senderId", senderId.toString())
                put("createdAt", now)
            },
            now,
        )
    }
}

/** Sends a queued notification to every signed-in device of the recipient. Runs in the outbox worker. */
class PushDelivery(
    private val sender: PushSender,
    private val tokens: PushTokens,
    private val chats: Chats,
    private val listings: Listings,
    private val users: Users,
    private val clock: Clock,
) {
    private val log = LoggerFactory.getLogger(PushDelivery::class.java)

    fun deliver(tx: Tx, payload: JsonObject) {
        val now = clock.millis()
        // A "new message" alert that arrives much later is noise: the person has opened the app by then.
        if (now - payload.string("createdAt").toLong() > STALE_AFTER_MILLIS) return
        val userId = UUID.fromString(payload.string("userId"))
        val conversation = chats.find(tx, UUID.fromString(payload.string("conversationId"))) ?: return
        val devices = tokens.active(tx, userId, now)
        if (devices.isEmpty()) return
        val senderName = users.publicUser(tx, UUID.fromString(payload.string("senderId")))?.displayName ?: "Tezgah"
        val listing = listings.row(tx, conversation.listingId)?.title.orEmpty()
        val message = PushMessage(
            title = senderName,
            body = if (listing.isEmpty()) "Yeni mesajın var" else "“$listing” hakkında yeni mesaj",
            tag = conversation.id.toString(),
            data = mapOf("type" to "chat_message", "conversationId" to conversation.id.toString()),
        )
        var failed = 0
        for (token in devices) {
            when (val result = sender.send(token, message)) {
                PushResult.Sent -> Unit

                PushResult.Unregistered -> tokens.delete(tx, token)

                is PushResult.Failed -> {
                    failed++
                    log.warn("Push to a device failed: {}", result.reason)
                }
            }
        }
        // Retried by the outbox only when no device got it, so a working phone isn't notified twice.
        check(failed == 0 || failed < devices.size) { "Push failed on all $failed devices" }
    }

    companion object {
        const val STALE_AFTER_MILLIS = 10 * 60_000L
    }
}
