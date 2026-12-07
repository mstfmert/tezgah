package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.chat.ChatHub
import io.github.mstfmert.tezgah.server.db.ChatRepository
import io.github.mstfmert.tezgah.server.throwIfAny
import io.github.mstfmert.tezgah.shared.ChatEvent
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SendMessageRequest
import io.github.mstfmert.tezgah.shared.StartConversationRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.websocket.webSocket

fun Route.chatRoutes(chats: ChatRepository, hub: ChatHub) {
    authenticate(AUTH_JWT) {
        post("/api/conversations") {
            val body = call.receive<StartConversationRequest>()
            call.respond(chats.start(body.listingId, call.userId()))
        }

        get("/api/conversations") {
            call.respond(chats.list(call.userId()))
        }

        get("/api/conversations/{id}/messages") {
            val id = call.longParam("id")
            val userId = call.userId()
            if (!chats.participants(id).contains(userId)) throw ApiException.notFound("Conversation")
            val limit = (call.optionalLong("limit")?.toInt() ?: 50).coerceIn(1, 100)
            call.respond(chats.messages(id, userId, call.optionalLong("before"), limit))
        }

        post("/api/conversations/{id}/messages") {
            val id = call.longParam("id")
            val userId = call.userId()
            val participants = chats.participants(id)
            if (!participants.contains(userId)) throw ApiException.notFound("Conversation")
            val body = call.receive<SendMessageRequest>()
            Rules.validateMessage(body.text).throwIfAny()
            val message = chats.send(id, userId, body.text)
            hub.send(participants.both, ChatEvent.NewMessage(message))
            call.respond(HttpStatusCode.Created, message)
        }

        // Push channel: the server only sends events here; clients send messages over REST so every
        // message gets a normal HTTP status and can be retried.
        webSocket("/api/ws") {
            val userId = call.userId()
            hub.join(userId, this)
            try {
                for (frame in incoming) { /* ignore client frames */ }
            } finally {
                hub.leave(userId, this)
            }
        }
    }
}
