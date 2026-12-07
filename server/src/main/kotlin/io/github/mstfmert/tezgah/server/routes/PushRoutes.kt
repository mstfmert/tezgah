package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.push.PushTokens
import io.github.mstfmert.tezgah.shared.PushTokenRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.put
import java.time.Clock

fun Route.pushRoutes(db: Database, tokens: PushTokens, clock: Clock) {
    authenticate(AUTH_JWT) {
        put("$API/me/push-token") {
            val principal = call.principalOrThrow()
            val token = call.receive<PushTokenRequest>().token.trim()
            // FCM tokens are about 160 characters of URL-safe base64 and a colon.
            if (token.length !in 20..4096 || token.any { it.isWhitespace() || it.isISOControl() }) throw ApiException.badRequest("Invalid token")
            db.tx { tokens.register(this, token, principal.userId, principal.sessionId, clock.millis()) }
            call.respond(HttpStatusCode.NoContent)
        }
        delete("$API/me/push-token") {
            val principal = call.principalOrThrow()
            db.tx { tokens.unregisterSession(this, principal.sessionId) }
            call.respond(HttpStatusCode.NoContent)
        }
    }
}
