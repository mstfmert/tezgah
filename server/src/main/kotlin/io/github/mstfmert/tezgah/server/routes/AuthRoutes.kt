package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.auth.Sessions
import io.github.mstfmert.tezgah.server.services.AccountService
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.RefreshRequest
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import io.ktor.server.routing.route

fun Route.authRoutes(accounts: AccountService, sessions: Sessions) {
    route("$API/auth") {
        rateLimit(AUTH_LIMIT) {
            post("/register") {
                call.respond(HttpStatusCode.Created, accounts.register(call.receive<RegisterRequest>(), call.deviceName()))
            }
            post("/login") {
                call.respond(accounts.login(call.receive<LoginRequest>(), call.deviceName()))
            }
            post("/refresh") {
                val (tokens, _) = sessions.refresh(call.receive<RefreshRequest>().refreshToken)
                call.respond(tokens)
            }
        }
        authenticate(AUTH_JWT) {
            post("/logout") {
                val principal = call.principalOrThrow()
                sessions.revoke(principal.userId, principal.sessionId)
                call.respond(HttpStatusCode.NoContent)
            }
            post("/logout-all") {
                accounts.logoutAll(call.userId())
                call.respond(HttpStatusCode.NoContent)
            }
        }
    }
}
