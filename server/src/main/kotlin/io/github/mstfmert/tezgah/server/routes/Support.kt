package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.auth.IntegrityCheck
import io.github.mstfmert.tezgah.server.auth.UserPrincipal
import io.github.mstfmert.tezgah.shared.IntegrityRequest
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.principal
import io.ktor.server.plugins.ratelimit.RateLimitName
import java.util.UUID

const val AUTH_JWT = "jwt"
const val API = "/api/v1"

val AUTH_LIMIT = RateLimitName("auth")
val MESSAGE_LIMIT = RateLimitName("messages")
val LISTING_LIMIT = RateLimitName("listings")
val REPORT_LIMIT = RateLimitName("reports")

fun ApplicationCall.principalOrNull(): UserPrincipal? = principal<UserPrincipal>()

fun ApplicationCall.principalOrThrow(): UserPrincipal = principalOrNull() ?: throw ApiException.unauthorized()

fun ApplicationCall.userId(): UUID = principalOrThrow().userId

fun ApplicationCall.uuidParam(name: String): UUID =
    Ids.parse(parameters[name]) ?: throw ApiException.notFound("Resource")

fun ApplicationCall.optionalLong(name: String): Long? =
    request.queryParameters[name]?.let { it.toLongOrNull() ?: throw ApiException.badRequest("Invalid $name") }

/** Device label for the sessions screen, from the app's X-Device-Name header. */
fun ApplicationCall.deviceName(): String =
    request.headers["X-Device-Name"]?.filter { !it.isISOControl() }?.trim()?.take(60).orEmpty().ifEmpty { "Unknown device" }

/** Refuses requests that don't come from the genuine app, when an integrity check is configured. */
suspend fun ApplicationCall.requireIntegrity(check: IntegrityCheck, requestHash: String) {
    if (!check.allows(request.headers[IntegrityRequest.HEADER], requestHash)) {
        throw ApiException(HttpStatusCode.Forbidden, "integrity_failed", "Update the app from Google Play and try again")
    }
}
