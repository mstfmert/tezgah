package io.github.mstfmert.tezgah.server.auth

import io.github.mstfmert.tezgah.server.crypto.Crypto
import java.time.Clock
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/**
 * One-time tickets for opening the chat WebSocket. Browsers and many clients can't set headers on
 * a WebSocket handshake, and a token in a URL ends up in logs; a ticket is useless after 30 seconds
 * or after one use. Kept in memory: a multi-instance deployment would move this to Redis.
 */
class WsTickets(private val clock: Clock, private val lifetimeMillis: Long = 30_000) {
    private class Entry(val principal: UserPrincipal, val expiresAt: Long)
    private val tickets = ConcurrentHashMap<String, Entry>()

    fun issue(principal: UserPrincipal): Pair<String, Long> {
        val now = clock.millis()
        tickets.entries.removeIf { it.value.expiresAt < now }
        val ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(Crypto.randomBytes(24))
        val expiresAt = now + lifetimeMillis
        tickets[ticket] = Entry(principal, expiresAt)
        return ticket to expiresAt
    }

    fun redeem(ticket: String?): UserPrincipal? {
        val entry = ticket?.let { tickets.remove(it) } ?: return null
        return entry.principal.takeIf { entry.expiresAt >= clock.millis() }
    }
}
