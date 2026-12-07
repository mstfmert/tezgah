package io.github.mstfmert.tezgah.server

import io.github.mstfmert.tezgah.server.auth.AccessTokens
import io.github.mstfmert.tezgah.server.auth.IntegrityCheck
import io.github.mstfmert.tezgah.server.auth.LogSmsSender
import io.github.mstfmert.tezgah.server.auth.PlayIntegrityCheck
import io.github.mstfmert.tezgah.server.auth.Sessions
import io.github.mstfmert.tezgah.server.auth.SmsSender
import io.github.mstfmert.tezgah.server.auth.WsTickets
import io.github.mstfmert.tezgah.server.chat.ChatHub
import io.github.mstfmert.tezgah.server.crypto.FieldCrypto
import io.github.mstfmert.tezgah.server.crypto.MessageCrypto
import io.github.mstfmert.tezgah.server.db.Chats
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.IdempotencyKeys
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.server.db.Moderation
import io.github.mstfmert.tezgah.server.db.PhoneCodes
import io.github.mstfmert.tezgah.server.db.Safety
import io.github.mstfmert.tezgah.server.db.SavedSearches
import io.github.mstfmert.tezgah.server.db.Users
import io.github.mstfmert.tezgah.server.jobs.Outbox
import io.github.mstfmert.tezgah.server.jobs.OutboxWorker
import io.github.mstfmert.tezgah.server.jobs.string
import io.github.mstfmert.tezgah.server.media.LocalMediaStorage
import io.github.mstfmert.tezgah.server.media.MediaStorage
import io.github.mstfmert.tezgah.server.media.S3MediaStorage
import io.github.mstfmert.tezgah.server.push.FcmPushSender
import io.github.mstfmert.tezgah.server.push.GoogleServiceAccount
import io.github.mstfmert.tezgah.server.push.LogPushSender
import io.github.mstfmert.tezgah.server.push.PushDelivery
import io.github.mstfmert.tezgah.server.push.PushSender
import io.github.mstfmert.tezgah.server.push.PushTokens
import io.github.mstfmert.tezgah.server.routes.ANDROID_PACKAGE
import io.github.mstfmert.tezgah.server.routes.AUTH_JWT
import io.github.mstfmert.tezgah.server.routes.AUTH_LIMIT
import io.github.mstfmert.tezgah.server.routes.LISTING_LIMIT
import io.github.mstfmert.tezgah.server.routes.MESSAGE_LIMIT
import io.github.mstfmert.tezgah.server.routes.REPORT_LIMIT
import io.github.mstfmert.tezgah.server.routes.adminRoutes
import io.github.mstfmert.tezgah.server.routes.authRoutes
import io.github.mstfmert.tezgah.server.routes.chatRoutes
import io.github.mstfmert.tezgah.server.routes.listingRoutes
import io.github.mstfmert.tezgah.server.routes.meRoutes
import io.github.mstfmert.tezgah.server.routes.principalOrNull
import io.github.mstfmert.tezgah.server.routes.publicRoutes
import io.github.mstfmert.tezgah.server.routes.pushRoutes
import io.github.mstfmert.tezgah.server.routes.webRoutes
import io.github.mstfmert.tezgah.server.services.AccountService
import io.github.mstfmert.tezgah.server.services.ChatService
import io.github.mstfmert.tezgah.server.services.ListingService
import io.github.mstfmert.tezgah.server.services.ModerationService
import io.github.mstfmert.tezgah.server.services.PhoneService
import io.github.mstfmert.tezgah.server.services.SafetyService
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.DefaultCatalog
import io.github.mstfmert.tezgah.shared.ErrorResponse
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.compression.Compression
import io.ktor.server.plugins.compression.gzip
import io.ktor.server.plugins.compression.minimumSize
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.path
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.event.Level
import java.util.UUID
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

fun main() {
    val config = AppConfig.fromEnvironment()
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port, host = "0.0.0.0") { module(config) }.start(wait = true)
}

/** Everything the routes need, wired once. Tests build the same graph against a throwaway database. */
class Services(
    val config: AppConfig,
    val catalog: CatalogDto = DefaultCatalog.catalog,
    val sms: SmsSender = LogSmsSender(),
    integrity: IntegrityCheck? = null,
    pushSender: PushSender? = null,
) {
    val integrity: IntegrityCheck = integrity
        ?: config.playIntegrityServiceAccount?.let { PlayIntegrityCheck(GoogleServiceAccount.parse(it), ANDROID_PACKAGE, config.clock) }
        ?: IntegrityCheck.Off
    val db = Database.connect(config.databaseUrl, config.databaseUser, config.databasePassword, config.databasePoolSize)
    val media: MediaStorage = config.s3?.let { S3MediaStorage(it, config.clock) } ?: LocalMediaStorage(config.mediaDir)
    val tokens = AccessTokens(config)
    val sessions = Sessions(db, config, tokens)
    val tickets = WsTickets(config.clock)
    val hub = ChatHub()
    val fieldCrypto = FieldCrypto(config.keyring)
    val users = Users(fieldCrypto)
    val listings = Listings(catalog, media)
    val savedSearches = SavedSearches()
    val chats = Chats(MessageCrypto(config.keyring), media)
    val safety = Safety()
    val chat = ChatService(db, chats, listings, users, safety, hub, config.clock)
    val listingService = ListingService(db, listings, IdempotencyKeys(), chat, media, catalog, config.clock)
    val accounts = AccountService(db, config, users, sessions, listings, listingService, chats, chat, safety, hub)
    val safetyService = SafetyService(db, safety, listings, chats, users, config.clock)
    val phones = PhoneService(db, users, PhoneCodes(), fieldCrypto, sessions, accounts, sms, config.clock)
    val moderation = ModerationService(db, Moderation(fieldCrypto), listings, listingService, chats, chat, users, sessions, config.clock)
    val metrics = Metrics(db)
    val pushTokens = PushTokens()
    val pushSender: PushSender = pushSender
        ?: config.firebaseServiceAccount?.let { FcmPushSender(GoogleServiceAccount.parse(it), config.clock) }
        ?: LogPushSender()
    val pushDelivery = PushDelivery(this.pushSender, pushTokens, chats, listings, users, config.clock)
    val outbox = OutboxWorker(
        db,
        config.clock,
        mapOf(
            Outbox.MEDIA_DELETE to { _, payload -> payload.getValue("keys").jsonArray.forEach { media.delete(it.jsonPrimitive.content) } },
            Outbox.PURGE_MESSAGES to { tx, payload -> chats.purgeMessagesFrom(tx, UUID.fromString(payload.string("userId"))) },
            Outbox.PUSH_CHAT to { tx, payload -> pushDelivery.deliver(tx, payload) },
        ),
    )
}

fun Application.module(config: AppConfig, services: Services = Services(config)) {
    val s = services
    val jobs = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    monitor.subscribe(ApplicationStopped) {
        jobs.cancel()
        s.db.close()
    }
    runBlocking {
        val rebuilt = s.listings.rebuildSearchIfStale(s.db)
        if (rebuilt > 0) environment.log.info("Rebuilt search vectors for $rebuilt listings")
        if (config.seedDemoData) {
            DemoSeed(s).run {
                seedIfEmpty()
                ensureModerator()
            }
        }
        s.moderation.grantModerators(config.moderatorEmails)
    }
    if (config.runBackgroundJobs) s.outbox.start(jobs)

    s.metrics.install(this)
    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff")
        header("Referrer-Policy", "no-referrer")
    }
    install(CallId) {
        // Every request gets an id, returned in X-Request-Id and written to each log line, so a
        // user's bug report can be matched to server logs.
        retrieveFromHeader(HttpHeaders.XRequestId)
        generate { UUID.randomUUID().toString() }
        verify { it.length in 8..64 && it.all { c -> c.isLetterOrDigit() || c == '-' } }
        replyToHeader(HttpHeaders.XRequestId)
    }
    install(CallLogging) {
        level = Level.INFO
        callIdMdc("requestId")
        filter { it.request.path().startsWith("/api") }
    }
    install(Compression) {
        gzip { minimumSize(1024) }
    }
    install(ContentNegotiation) { json(TezgahJson) }
    install(WebSockets) {
        pingPeriod = 20.seconds
        timeout = 40.seconds
        maxFrameSize = 64 * 1024
    }
    install(RateLimit) {
        register(AUTH_LIMIT) {
            rateLimiter(limit = config.authRequestsPerMinute, refillPeriod = 1.minutes)
            requestKey { it.request.origin.remoteHost }
        }
        register(MESSAGE_LIMIT) {
            rateLimiter(limit = config.messagesPerMinute, refillPeriod = 1.minutes)
            requestKey { it.userKey() }
        }
        register(LISTING_LIMIT) {
            rateLimiter(limit = config.listingsPerHour, refillPeriod = 1.hours)
            requestKey { it.userKey() }
        }
        register(REPORT_LIMIT) {
            rateLimiter(limit = config.reportsPerHour, refillPeriod = 1.hours)
            requestKey { it.userKey() }
        }
    }
    install(Authentication) {
        jwt(AUTH_JWT) {
            realm = "tezgah"
            verifier(s.tokens.verifier)
            validate { credential -> AccessTokens.principal(credential.payload.subject, credential.payload.getClaim(AccessTokens.SESSION).asString()) }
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
            call.respond(status, ErrorResponse("rate_limited", "Too many requests, try again in a minute"))
        }
    }

    routing {
        publicRoutes(config, s.catalog, s.media, s.accounts, s.moderation)
        adminRoutes(s.moderation)
        authRoutes(s.accounts, s.sessions, s.phones, s.integrity)
        meRoutes(s.db, s.accounts, s.sessions, s.listings, s.safetyService, s.phones, s.integrity)
        listingRoutes(s.db, s.listings, s.users, s.listingService, s.catalog, config.clock, s.savedSearches)
        chatRoutes(s.chat, s.hub, s.tickets, s.sessions)
        pushRoutes(s.db, s.pushTokens, config.clock)
        webRoutes(config, s.db, s.listings)
        metricsRoute(s.metrics, config.metricsToken)
    }
}

/** Per-user rate limits; falls back to the client address for unauthenticated calls. */
private fun ApplicationCall.userKey(): Any = principalOrNull()?.userId ?: request.origin.remoteHost
