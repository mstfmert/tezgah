package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.auth.JwtService
import io.github.mstfmert.tezgah.server.auth.PasswordHasher
import io.github.mstfmert.tezgah.server.db.UserRepository
import io.github.mstfmert.tezgah.server.throwIfAny
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.Rules
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route

val AUTH_RATE_LIMIT = RateLimitName("auth")

fun Route.authRoutes(users: UserRepository, jwt: JwtService) {
    rateLimit(AUTH_RATE_LIMIT) {
        route("/api/auth") {
            post("/register") {
                val body = call.receive<RegisterRequest>()
                Rules.validate(body).throwIfAny()
                val email = body.email.trim().lowercase()
                val user = users.create(email, PasswordHasher.hash(body.password), body.displayName.trim())
                    ?: throw ApiException(HttpStatusCode.Conflict, "email_taken", "This email is already registered")
                call.respond(HttpStatusCode.Created, AuthResponse(jwt.issue(user.id), user))
            }

            post("/login") {
                val body = call.receive<LoginRequest>()
                val found = users.findByEmail(body.email.trim().lowercase())
                // Always run one bcrypt check so unknown emails take as long as wrong passwords.
                val ok = PasswordHasher.verify(body.password, found?.passwordHash ?: PasswordHasher.dummyHash) && found != null
                if (!ok) throw ApiException(HttpStatusCode.Unauthorized, "invalid_credentials", "Email or password is wrong")
                call.respond(AuthResponse(jwt.issue(found.user.id), found.user))
            }
        }
    }

    authenticate(AUTH_JWT) {
        get("/api/me") {
            val user = users.findById(call.userId()) ?: throw ApiException.notFound("User")
            call.respond(user)
        }
    }
}
