package io.github.mstfmert.tezgah.server.chat

import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.close
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Open WebSocket sessions per user, and fan-out of chat events to them. Single-instance; with
 * several server instances, events would go through Postgres LISTEN/NOTIFY or Redis pub/sub.
 */
class ChatHub {
    private val log = LoggerFactory.getLogger(ChatHub::class.java)
    private val sessions = ConcurrentHashMap<UUID, CopyOnWriteArraySet<WebSocketSession>>()

    fun join(userId: UUID, session: WebSocketSession) {
        sessions.computeIfAbsent(userId) { CopyOnWriteArraySet() }.add(session)
    }

    fun leave(userId: UUID, session: WebSocketSession) {
        sessions.computeIfPresent(userId) { _, set -> set.apply { remove(session) }.takeIf { it.isNotEmpty() } }
    }

    fun connectedSessions(userId: UUID): Int = sessions[userId]?.size ?: 0

    suspend fun send(userIds: Collection<UUID>, event: ChatEvent) {
        val text = TezgahJson.encodeToString(ChatEvent.serializer(), event)
        for (userId in userIds.distinct()) {
            sessions[userId]?.forEach { session ->
                runCatching { session.send(Frame.Text(text)) }
                    .onFailure { log.debug("Dropping closed session for user {}", userId) }
            }
        }
    }

    /** Closes every socket of a user, e.g. after they signed out everywhere or deleted the account. */
    suspend fun disconnect(userId: UUID) {
        sessions.remove(userId)?.forEach { runCatching { it.close() } }
    }
}
