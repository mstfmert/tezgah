package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.auth.IntegrityCheck
import io.github.mstfmert.tezgah.server.auth.Sessions
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.services.AccountService
import io.github.mstfmert.tezgah.server.services.PhoneService
import io.github.mstfmert.tezgah.server.services.SafetyService
import io.github.mstfmert.tezgah.shared.DeleteAccountRequest
import io.github.mstfmert.tezgah.shared.IntegrityRequest
import io.github.mstfmert.tezgah.shared.PhoneCodeCheck
import io.github.mstfmert.tezgah.shared.PhoneCodeRequest
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route

fun Route.meRoutes(
    db: Database,
    accounts: AccountService,
    sessions: Sessions,
    listings: Listings,
    safety: SafetyService,
    phones: PhoneService,
    integrity: IntegrityCheck,
) {
    authenticate(AUTH_JWT) {
        route("$API/me") {
            get { call.respond(accounts.me(call.userId())) }

            patch { call.respond(accounts.update(call.userId(), call.receive<UpdateMeRequest>())) }

            rateLimit(AUTH_LIMIT) {
                post("/phone/code") {
                    val phone = call.receive<PhoneCodeRequest>().phone
                    call.requireIntegrity(integrity, IntegrityRequest.phoneCode(phone))
                    call.respond(HttpStatusCode.Accepted, phones.startVerification(call.userId(), phone))
                }
                post("/phone") {
                    val check = call.receive<PhoneCodeCheck>()
                    call.respond(phones.confirm(call.userId(), check.phone, check.code))
                }
                delete("/phone") { call.respond(phones.remove(call.userId())) }
                // Deleting needs the password again, so a stolen phone with an open session can't do it.
                delete {
                    accounts.delete(call.userId(), call.receive<DeleteAccountRequest>().password)
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/export") {
                    val principal = call.principalOrThrow()
                    val json = accounts.export(principal.userId, principal.sessionId)
                    call.response.header(
                        HttpHeaders.ContentDisposition,
                        ContentDisposition.Attachment.withParameter(ContentDisposition.Parameters.FileName, "tezgah-data.json").toString(),
                    )
                    call.respondText(json, ContentType.Application.Json)
                }
            }

            get("/listings") {
                val userId = call.userId()
                call.respond(db.read { listings.bySeller(this, userId, userId, includeHidden = true) })
            }

            get("/favorites") {
                val userId = call.userId()
                call.respond(db.read { listings.favorites(this, userId) })
            }

            get("/sessions") {
                val principal = call.principalOrThrow()
                call.respond(sessions.list(principal.userId, principal.sessionId))
            }

            delete("/sessions/{id}") {
                if (!sessions.revoke(call.userId(), call.uuidParam("id"))) throw ApiException.notFound("Session")
                call.respond(HttpStatusCode.NoContent)
            }

            get("/blocks") { call.respond(safety.blocked(call.userId())) }
        }

        put("$API/blocks/{userId}") {
            safety.block(call.userId(), call.uuidParam("userId"))
            call.respond(HttpStatusCode.NoContent)
        }

        delete("$API/blocks/{userId}") {
            safety.unblock(call.userId(), call.uuidParam("userId"))
            call.respond(HttpStatusCode.NoContent)
        }

        rateLimit(REPORT_LIMIT) {
            post("$API/reports") {
                safety.report(call.userId(), call.receive())
                call.respond(HttpStatusCode.Accepted)
            }
        }
    }
}
