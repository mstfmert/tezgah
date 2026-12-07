package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.services.ModerationService
import io.github.mstfmert.tezgah.server.services.ResolveCaseRequest
import io.github.mstfmert.tezgah.server.services.ResolveTakedownRequest
import io.github.mstfmert.tezgah.shared.ReportTarget
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.auth.authenticate
import io.ktor.server.http.content.staticResources
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

@Serializable
data class UnsuspendRequest(val note: String = "")

/** Moderation answers carry personal data: never cache them anywhere. */
private val NoStore = createRouteScopedPlugin("NoStore") {
    onCall { call -> call.response.headers.append("Cache-Control", "no-store") }
}

/**
 * The admin page is static and talks to the API with a bearer token kept in the tab's memory,
 * so there are no cookies to forge and no CSRF to defend against. The strict policy below allows
 * nothing but its own files: no inline script, no third-party code, no framing.
 */
private val AdminPageHeaders = createRouteScopedPlugin("AdminPageHeaders") {
    onCall { call ->
        with(call.response.headers) {
            append(
                "Content-Security-Policy",
                "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; connect-src 'self'; " +
                    "frame-ancestors 'none'; base-uri 'none'; form-action 'none'",
            )
            append("X-Frame-Options", "DENY")
            append("Cache-Control", "no-store")
        }
    }
}

fun Route.adminRoutes(moderation: ModerationService) {
    route("/admin") {
        install(AdminPageHeaders)
        staticResources("/", "admin")
    }

    authenticate(AUTH_JWT) {
        route("$API/admin") {
            install(NoStore)

            get("/me") { call.respond(moderation.requireModerator(call.userId())) }

            get("/reports") {
                call.moderator(moderation)
                call.respond(moderation.cases())
            }
            post("/reports/{target}/{id}/resolve") {
                val moderatorId = call.moderator(moderation)
                val target = ReportTarget.entries.firstOrNull { it.name == call.parameters["target"]?.uppercase() }
                    ?: throw ApiException.notFound("Case")
                moderation.resolveCase(moderatorId, target, call.uuidParam("id"), call.receive<ResolveCaseRequest>())
                call.respond(HttpStatusCode.NoContent)
            }

            get("/takedowns") {
                call.moderator(moderation)
                call.respond(moderation.takedowns())
            }
            post("/takedowns/{id}/resolve") {
                val moderatorId = call.moderator(moderation)
                moderation.resolveTakedown(moderatorId, call.uuidParam("id"), call.receive<ResolveTakedownRequest>())
                call.respond(HttpStatusCode.NoContent)
            }

            get("/suspended") {
                call.moderator(moderation)
                call.respond(moderation.suspended())
            }
            post("/users/{id}/unsuspend") {
                val moderatorId = call.moderator(moderation)
                moderation.unsuspend(moderatorId, call.uuidParam("id"), call.receive<UnsuspendRequest>().note)
                call.respond(HttpStatusCode.NoContent)
            }

            get("/log") {
                call.moderator(moderation)
                call.respond(moderation.recentLog())
            }
        }
    }
}

/** The signed-in moderator's id; the role is read from the database on every call. */
private suspend fun ApplicationCall.moderator(moderation: ModerationService) = userId().also { moderation.requireModerator(it) }
