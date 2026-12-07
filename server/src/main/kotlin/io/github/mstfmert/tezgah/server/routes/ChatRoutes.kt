package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.auth.Sessions
import io.github.mstfmert.tezgah.server.auth.WsTickets
import io.github.mstfmert.tezgah.server.chat.ChatHub
import io.github.mstfmert.tezgah.server.services.ChatService
import io.github.mstfmert.tezgah.shared.ReadRequest
import io.github.mstfmert.tezgah.shared.RespondOfferRequest
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.SendOfferRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.github.mstfmert.tezgah.shared.WsTicketDto
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close

fun Route.chatRoutes(chat: ChatService, hub: ChatHub, tickets: WsTickets, sessions: Sessions) {
    authenticate(AUTH_JWT) {
        post("$API/conversations") {
            val listingId = Ids.parse(call.receive<StartConversationRequest>().listingId) ?: throw ApiException.notFound("Listing")
            call.respond(chat.start(call.userId(), listingId))
        }

        get("$API/conversations") { call.respond(chat.list(call.userId())) }

        get("$API/conversations/{id}") { call.respond(chat.get(call.userId(), call.uuidParam("id"))) }

        get("$API/conversations/{id}/messages") {
            val after = call.optionalLong("afterSeq")
            val before = call.optionalLong("beforeSeq")
            if (after != null && before != null) throw ApiException.badRequest("Use afterSeq or beforeSeq, not both")
            val limit = (call.optionalLong("limit")?.toInt() ?: 50).coerceIn(1, 100)
            call.respond(chat.messages(call.userId(), call.uuidParam("id"), after, before, limit))
        }

        rateLimit(MESSAGE_LIMIT) {
            post("$API/conversations/{id}/messages") {
                call.respond(HttpStatusCode.Created, chat.send(call.userId(), call.uuidParam("id"), call.receive<SendMessageRequest>()))
            }

            post("$API/conversations/{id}/offers") {
                call.respond(HttpStatusCode.Created, chat.offer(call.userId(), call.uuidParam("id"), call.receive<SendOfferRequest>()))
            }
        }

        post("$API/conversations/{id}/offers/{offerId}/respond") {
            val accept = call.receive<RespondOfferRequest>().accept
            call.respond(chat.respond(call.userId(), call.uuidParam("id"), call.uuidParam("offerId"), accept))
        }

        post("$API/conversations/{id}/read") {
            chat.markRead(call.userId(), call.uuidParam("id"), call.receive<ReadRequest>().upToSeq)
            call.respond(HttpStatusCode.NoContent)
        }

        post("$API/ws-ticket") {
            val principal = call.principalOrThrow()
            if (!sessions.isActive(principal.sessionId)) throw ApiException.unauthorized()
            val (ticket, expiresAt) = tickets.issue(principal)
            call.respond(WsTicketDto(ticket, expiresAt))
        }
    }

    // Push channel: the server only sends events here. Messages go over REST, so every send gets a
    // normal HTTP status and can be retried safely with its clientMessageId.
    webSocket("$API/ws") {
        val principal = tickets.redeem(call.request.queryParameters["ticket"])
        if (principal == null) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "invalid ticket"))
            return@webSocket
        }
        hub.join(principal.userId, this)
        try {
            for (frame in incoming) { /* client frames are ignored */ }
        } finally {
            hub.leave(principal.userId, this)
        }
    }
}
