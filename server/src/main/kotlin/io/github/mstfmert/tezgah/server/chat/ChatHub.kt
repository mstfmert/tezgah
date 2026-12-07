package io.github.mstfmert.tezgah.server.chat

import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/** Tracks open WebSocket sessions per user and fans chat events out to them. */
class ChatHub {
    private val log = LoggerFactory.getLogger(ChatHub::class.java)
    private val sessions = ConcurrentHashMap<Long, CopyOnWriteArraySet<WebSocketSession>>()

    fun join(userId: Long, session: WebSocketSession) {
        sessions.computeIfAbsent(userId) { CopyOnWriteArraySet() }.add(session)
    }

    fun leave(userId: Long, session: WebSocketSession) {
        sessions.computeIfPresent(userId) { _, set -> set.apply { remove(session) }.takeIf { it.isNotEmpty() } }
    }

    fun connectedSessions(userId: Long): Int = sessions[userId]?.size ?: 0

    suspend fun send(userIds: Collection<Long>, event: ChatEvent) {
        val text = TezgahJson.encodeToString(ChatEvent.serializer(), event)
        for (userId in userIds.distinct()) {
            sessions[userId]?.forEach { session ->
                runCatching { session.send(Frame.Text(text)) }
                    .onFailure { log.debug("Dropping closed session for user {}", userId) }
            }
        }
    }
}
