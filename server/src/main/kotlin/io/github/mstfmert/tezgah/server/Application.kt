package io.github.mstfmert.tezgah.server

import io.github.mstfmert.tezgah.server.auth.JwtService
import io.github.mstfmert.tezgah.server.chat.ChatHub
import io.github.mstfmert.tezgah.server.db.ChatRepository
import io.github.mstfmert.tezgah.server.db.DatabaseFactory
import io.github.mstfmert.tezgah.server.db.ListingRepository
import io.github.mstfmert.tezgah.server.db.UserRepository
import io.github.mstfmert.tezgah.server.routes.AUTH_JWT
import io.github.mstfmert.tezgah.server.routes.AUTH_RATE_LIMIT
import io.github.mstfmert.tezgah.server.routes.authRoutes
import io.github.mstfmert.tezgah.server.routes.chatRoutes
import io.github.mstfmert.tezgah.server.routes.listingRoutes
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.JWTPrincipal
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import kotlinx.coroutines.runBlocking
import org.slf4j.event.Level
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

fun main() {
    val config = AppConfig.fromEnvironment()
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port, host = "0.0.0.0") { module(config) }.start(wait = true)
}

fun Application.module(config: AppConfig) {
    val db = DatabaseFactory.open(config.databasePath)
    val users = UserRepository(db)
    val listings = ListingRepository(db)
    val chats = ChatRepository(db)
    val images = ImageStore(config.uploadDir)
    val jwt = JwtService(config)
    val hub = ChatHub()

    if (config.seedDemoData) runBlocking { DemoSeed(users, listings, chats, images).seedIfEmpty() }

    install(ContentNegotiation) { json(TezgahJson) }
    install(CallLogging) {
        level = Level.INFO
        filter { it.request.path().startsWith("/api") }
    }
    install(WebSockets) {
        pingPeriod = 20.seconds
        timeout = 40.seconds
    }
    install(RateLimit) {
        register(AUTH_RATE_LIMIT) {
            rateLimiter(limit = config.authRequestsPerMinute, refillPeriod = 1.minutes)
            requestKey { it.request.origin.remoteHost }
        }
    }
    install(Authentication) {
        jwt(AUTH_JWT) {
            realm = "tezgah"
            verifier(jwt.verifier)
            validate { credential ->
                credential.payload.getClaim(JwtService.USER_ID).asLong()?.let { JWTPrincipal(credential.payload) }
            }
            challenge { _, _ ->
                call.respond(HttpStatusCode.Unauthorized, ErrorResponse("unauthorized", "Sign in first"))
            }
        }
    }
    install(StatusPages) {
        exception<ApiException> { call, e ->
            call.respond(e.status, ErrorResponse(e.code, e.message, e.fields))
        }
        exception<BadRequestException> { call, _ ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Malformed request"))
        }
        exception<java.io.IOException> { call, e ->
            // Ktor signals a multipart body over formFieldLimit with a plain IOException.
            if (e.message.orEmpty().contains("exceeds limit")) {
                val tooLarge = ApiException.tooLarge()
                call.respond(tooLarge.status, ErrorResponse(tooLarge.code, tooLarge.message))
            } else {
                call.application.environment.log.warn("I/O error on ${call.request.path()}: ${e.message}")
                call.respond(HttpStatusCode.BadRequest, ErrorResponse("bad_request", "Could not read the request"))
            }
        }
        exception<Throwable> { call, e ->
            call.application.environment.log.error("Unhandled error on ${call.request.path()}", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("internal", "Something went wrong"))
        }
        status(HttpStatusCode.TooManyRequests) { call, status ->
            call.respond(status, ErrorResponse("rate_limited", "Too many attempts, try again in a minute"))
        }
    }

    routing {
        get("/health") { call.respondText("ok") }
        authRoutes(users, jwt)
        listingRoutes(listings, images)
        chatRoutes(chats, hub)
    }
}
