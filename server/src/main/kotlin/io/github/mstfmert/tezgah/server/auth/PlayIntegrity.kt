package io.github.mstfmert.tezgah.server.auth

import io.github.mstfmert.tezgah.server.push.GoogleAccessTokens
import io.github.mstfmert.tezgah.server.push.GoogleServiceAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Clock
import java.time.Duration

/** Why a Play Integrity verdict was refused; logged and counted, never shown to the client. */
enum class IntegrityRefusal {
    MISSING_TOKEN,
    DECODE_FAILED,
    WRONG_PACKAGE,
    WRONG_REQUEST,
    STALE,
    UNRECOGNIZED_APP,
    DEVICE_NOT_TRUSTED,
}

/**
 * Judges a decoded verdict (`tokenPayloadExternal`). The token must be for this app, for this very
 * request (the hash of what is being asked for), recent, from a build Google Play recognizes, and
 * from a device that passes Android's integrity checks. Returns null when all of that holds.
 */
fun judgeVerdict(payload: JsonObject, packageName: String, requestHash: String, now: Long, maxAgeMs: Long): IntegrityRefusal? {
    fun JsonObject.obj(name: String) = this[name]?.jsonObject
    fun JsonObject.text(name: String) = this[name]?.jsonPrimitive?.content
    val request = payload.obj("requestDetails")
    val issuedAt = request?.text("timestampMillis")?.toLongOrNull()
    val app = payload.obj("appIntegrity")?.text("appRecognitionVerdict")
    val device = payload.obj("deviceIntegrity")?.get("deviceRecognitionVerdict")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
    return when {
        request == null || issuedAt == null -> IntegrityRefusal.DECODE_FAILED
        request.text("requestPackageName") != packageName -> IntegrityRefusal.WRONG_PACKAGE
        request.text("requestHash") != requestHash -> IntegrityRefusal.WRONG_REQUEST
        now - issuedAt !in -maxAgeMs..maxAgeMs -> IntegrityRefusal.STALE
        app != "PLAY_RECOGNIZED" -> IntegrityRefusal.UNRECOGNIZED_APP
        "MEETS_DEVICE_INTEGRITY" !in device && "MEETS_STRONG_INTEGRITY" !in device -> IntegrityRefusal.DEVICE_NOT_TRUSTED
        else -> null
    }
}

/**
 * Google Play Integrity (standard requests). Decodes the token with Google's server API, using a
 * service account that has access to the app in Play Console, then [judgeVerdict]s it.
 * When Google can't be reached the request is refused: the check exists to protect the SMS budget,
 * so it fails closed.
 */
class PlayIntegrityCheck(
    account: GoogleServiceAccount,
    private val packageName: String,
    private val clock: Clock = Clock.systemUTC(),
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_S)).build(),
    private val baseUrl: String = "https://playintegrity.googleapis.com",
    private val maxAgeMs: Long = MAX_AGE_MS,
) : IntegrityCheck {
    private val log = LoggerFactory.getLogger(PlayIntegrityCheck::class.java)
    private val tokens = GoogleAccessTokens(account, "https://www.googleapis.com/auth/playintegrity", http, clock)

    override suspend fun allows(token: String?, requestHash: String): Boolean {
        val refusal = if (token.isNullOrBlank()) IntegrityRefusal.MISSING_TOKEN else check(token, requestHash)
        if (refusal != null) log.warn("Play Integrity refused a request: {}", refusal)
        return refusal == null
    }

    private suspend fun check(token: String, requestHash: String): IntegrityRefusal? = withContext(Dispatchers.IO) {
        val response = runCatching {
            http.send(
                HttpRequest.newBuilder(URI.create("$baseUrl/v1/$packageName:decodeIntegrityToken"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer ${tokens.get()}")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(buildJsonObject { put("integrity_token", token) }.toString()))
                    .build(),
                HttpResponse.BodyHandlers.ofString(),
            )
        }.getOrElse {
            log.warn("Play Integrity unreachable: {}", it.toString())
            return@withContext IntegrityRefusal.DECODE_FAILED
        }
        if (response.statusCode() != HTTP_OK) {
            // 400 is a forged or mangled token; anything else is on Google's side.
            log.warn("Play Integrity decode failed: HTTP {}", response.statusCode())
            return@withContext IntegrityRefusal.DECODE_FAILED
        }
        val payload = runCatching { Json.parseToJsonElement(response.body()).jsonObject.getValue("tokenPayloadExternal").jsonObject }
            .getOrNull() ?: return@withContext IntegrityRefusal.DECODE_FAILED
        judgeVerdict(payload, packageName, requestHash, clock.millis(), maxAgeMs)
    }

    private companion object {
        const val HTTP_OK = 200
        const val CONNECT_TIMEOUT_S = 5L

        /** Standard tokens are made on demand, so anything older than a few minutes is a replay. */
        const val MAX_AGE_MS = 5 * 60_000L
    }
}
