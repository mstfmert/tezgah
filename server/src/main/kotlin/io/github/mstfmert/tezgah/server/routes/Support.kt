package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.auth.JwtService
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.principal

const val AUTH_JWT = "jwt"

fun ApplicationCall.userIdOrNull(): Long? =
    principal<JWTPrincipal>()?.payload?.getClaim(JwtService.USER_ID)?.asLong()

fun ApplicationCall.userId(): Long =
    userIdOrNull() ?: throw ApiException(HttpStatusCode.Unauthorized, "unauthorized", "Sign in first")

fun ApplicationCall.longParam(name: String): Long =
    parameters[name]?.toLongOrNull() ?: throw ApiException.badRequest("Invalid $name")

fun ApplicationCall.optionalLong(name: String): Long? =
    request.queryParameters[name]?.let { it.toLongOrNull() ?: throw ApiException.badRequest("Invalid $name") }
