package io.github.mstfmert.tezgah.server.push

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Clock
import java.time.Duration
import java.util.Base64

/** The parts of a Google service account key file (JSON) needed to call Google APIs. */
class GoogleServiceAccount(val projectId: String, val clientEmail: String, val privateKey: RSAPrivateKey, val tokenUri: String) {
    companion object {
        fun parse(json: String): GoogleServiceAccount {
            val obj = Json.parseToJsonElement(json).jsonObject
            fun field(name: String) = obj[name]?.jsonPrimitive?.content ?: error("Service account JSON has no $name")
            val pem = field("private_key").lines().filter { !it.startsWith("-----") }.joinToString("")
            val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(pem))) as RSAPrivateKey
            return GoogleServiceAccount(field("project_id"), field("client_email"), key, field("token_uri"))
        }
    }
}

/**
 * Gets OAuth access tokens for a service account (the JWT bearer grant) and keeps each one until
 * shortly before it expires.
 */
class GoogleAccessTokens(
    private val account: GoogleServiceAccount,
    private val scope: String,
    private val http: HttpClient,
    private val clock: Clock,
) {
    private var token: String? = null
    private var expiresAt = 0L

    @Synchronized
    fun get(): String {
        val now = clock.millis()
        token?.takeIf { now < expiresAt - 60_000 }?.let { return it }
        val assertion = JWT.create()
            .withIssuer(account.clientEmail)
            .withAudience(account.tokenUri)
            .withClaim("scope", scope)
            .withIssuedAt(java.util.Date(now))
            .withExpiresAt(java.util.Date(now + 3_600_000))
            .sign(Algorithm.RSA256(null, account.privateKey))
        val form = "grant_type=" + URLEncoder.encode("urn:ietf:params:oauth:grant-type:jwt-bearer", StandardCharsets.UTF_8) +
            "&assertion=" + URLEncoder.encode(assertion, StandardCharsets.UTF_8)
        val response = http.send(
            HttpRequest.newBuilder(URI.create(account.tokenUri)).timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(),
            HttpResponse.BodyHandlers.ofString(),
        )
        check(response.statusCode() == 200) { "Google token request failed: ${response.statusCode()}" }
        val body = Json.parseToJsonElement(response.body()).jsonObject
        token = body.getValue("access_token").jsonPrimitive.content
        expiresAt = now + body.getValue("expires_in").jsonPrimitive.long * 1000
        return token!!
    }
}

/** Firebase Cloud Messaging, HTTP v1 API. */
class FcmPushSender(
    private val account: GoogleServiceAccount,
    private val clock: Clock = Clock.systemUTC(),
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
    private val baseUrl: String = "https://fcm.googleapis.com",
) : PushSender {
    private val tokens = GoogleAccessTokens(account, "https://www.googleapis.com/auth/firebase.messaging", http, clock)

    override fun send(token: String, message: PushMessage): PushResult {
        val response = try {
            http.send(
                HttpRequest.newBuilder(URI.create("$baseUrl/v1/projects/${account.projectId}/messages:send"))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer ${tokens.get()}")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body(token, message).toString())).build(),
                HttpResponse.BodyHandlers.ofString(),
            )
        } catch (e: Exception) {
            return PushResult.Failed(e.toString())
        }
        return when {
            response.statusCode() == 200 -> PushResult.Sent

            // UNREGISTERED (404), or a token that was never valid (400 naming the registration token).
            response.statusCode() == 404 || (response.statusCode() == 400 && "registration token" in response.body()) -> PushResult.Unregistered

            else -> PushResult.Failed("FCM ${response.statusCode()}: ${response.body().take(200)}")
        }
    }

    private fun body(token: String, message: PushMessage): JsonObject = buildJsonObject {
        putJsonObject("message") {
            put("token", token)
            putJsonObject("notification") {
                put("title", message.title)
                put("body", message.body)
            }
            putJsonObject("data") { message.data.forEach { (k, v) -> put(k, v) } }
            putJsonObject("android") {
                put("priority", "high")
                put("collapse_key", message.tag)
                putJsonObject("notification") {
                    put("tag", message.tag)
                    put("channel_id", "messages")
                }
            }
        }
    }
}
