package io.github.mstfmert.tezgah.server

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.joran.JoranConfigurator
import ch.qos.logback.core.status.Status
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.server.media.S3MediaStorage
import io.github.mstfmert.tezgah.server.media.S3Settings
import io.github.mstfmert.tezgah.server.media.SigV4
import io.github.mstfmert.tezgah.server.push.FcmPushSender
import io.github.mstfmert.tezgah.server.push.GoogleServiceAccount
import io.github.mstfmert.tezgah.server.push.PushMessage
import io.github.mstfmert.tezgah.server.push.PushResult
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.net.URI
import java.net.URLDecoder
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class InfrastructureTest {

    @Test
    fun `SigV4 matches the example in the AWS S3 documentation`() {
        // "Example: GET Object" from the S3 API reference (Authenticating requests, header-based).
        val authorization = SigV4.authorization(
            method = "GET",
            uri = URI.create("https://examplebucket.s3.amazonaws.com/test.txt"),
            headers = mapOf(
                "host" to "examplebucket.s3.amazonaws.com",
                "range" to "bytes=0-9",
                "x-amz-content-sha256" to "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
                "x-amz-date" to "20130524T000000Z",
            ),
            payloadHash = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            amzDate = "20130524T000000Z",
            region = "us-east-1",
            service = "s3",
            accessKey = "AKIAIOSFODNN7EXAMPLE",
            secretKey = "wJalrXUtnFEMI/K7MDENG/bPxRfiCYEXAMPLEKEY",
        )
        assertThat(authorization).isEqualTo(
            "AWS4-HMAC-SHA256 Credential=AKIAIOSFODNN7EXAMPLE/20130524/us-east-1/s3/aws4_request, " +
                "SignedHeaders=host;range;x-amz-content-sha256;x-amz-date, " +
                "Signature=f0e8bdb87c964420e857bd35b5d6ed310bd44f0170aba48dd91039c6036bdb41",
        )
    }

    @Test
    fun `photos go to the bucket and are deleted from it with the listing`() {
        val stored = mutableMapOf<String, ByteArray>()
        FakeHttp { request ->
            when (request.method) {
                "PUT" -> {
                    stored[request.path] = request.body
                    200 to ""
                }

                "DELETE" -> {
                    stored.remove(request.path)
                    204 to ""
                }

                else -> 405 to ""
            }
        }.use { s3 ->
            val settings = S3Settings(s3.url, "photos", "auto", "key-id", "secret", "https://cdn.example.com")
            serverTest(configure = { it.copy(s3 = settings) }) { env ->
                val seller = env.register()
                val listing = env.createListing(seller.token)
                val photo = env.client.uploadPhoto(seller.token, listing.id, jpeg()).body<PhotoDto>()

                assertThat(photo.url).startsWith("https://cdn.example.com/p/")
                assertThat(stored.keys.map { it.substringAfterLast('/') }.sorted())
                    .containsExactly(photo.url.substringAfterLast('/'), photo.thumbUrl.substringAfterLast('/')).inOrder()
                val put = s3.requests.first { it.method == "PUT" }
                assertThat(put.path).startsWith("/photos/p/")
                assertThat(put.headers["authorization"]).startsWith("AWS4-HMAC-SHA256 Credential=key-id/")
                assertThat(put.headers["cache-control"]).contains("immutable")
                assertThat(put.headers["x-amz-content-sha256"]).isEqualTo(SigV4.hex(SigV4.sha256(put.body)))

                assertThat(env.client.delete("/api/v1/listings/${listing.id}") { bearerAuth(seller.token) }.status).isEqualTo(HttpStatusCode.NoContent)
                env.services.outbox.runOnce()
                assertThat(stored).isEmpty()
            }
        }
    }

    @Test
    fun `S3 errors are reported, and deleting a missing photo is fine`() {
        FakeHttp { request -> if (request.method == "PUT") 403 to "<Error><Code>AccessDenied</Code></Error>" else 404 to "" }.use { s3 ->
            val storage = S3MediaStorage(S3Settings(s3.url, "photos", "auto", "k", "s", "https://cdn.example.com"))
            val key = "p/ab/01234567-89ab-7cde-8f01-23456789abcd_l.jpg"
            val error = runCatching { storage.put(key, byteArrayOf(1), "image/jpeg") }.exceptionOrNull()
            assertThat(error).hasMessageThat().contains("AccessDenied")
            storage.delete(key)
            // Only keys the server makes can be stored, whatever reaches the storage.
            assertThat(runCatching { storage.put("../../etc/passwd", byteArrayOf(1), "text/plain") }.isFailure).isTrue()
        }
    }

    @Test
    fun `FCM sender signs in as the service account and sends without message text`() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        var tokenRequests = 0
        FakeHttp { request ->
            when {
                request.path == "/token" -> {
                    tokenRequests++
                    val assertion = URLDecoder.decode(request.text.substringAfter("assertion="), Charsets.UTF_8)
                    val jwt = JWT.require(Algorithm.RSA256(keys.public as RSAPublicKey, null)).build().verify(assertion)
                    check(jwt.getClaim("scope").asString() == "https://www.googleapis.com/auth/firebase.messaging")
                    200 to """{"access_token":"ya29.test","expires_in":3600,"token_type":"Bearer"}"""
                }

                request.text.contains("gone-token") -> 404 to """{"error":{"status":"NOT_FOUND","details":[{"errorCode":"UNREGISTERED"}]}}"""

                request.text.contains("bad-token") -> 400 to """{"error":{"message":"The registration token is not a valid FCM registration token"}}"""

                request.text.contains("busy-token") -> 503 to "unavailable"

                else -> 200 to """{"name":"projects/demo/messages/1"}"""
            }
        }.use { google ->
            val pem = "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(keys.private.encoded) + "\n-----END PRIVATE KEY-----\n"
            val json = Json.encodeToString(
                mapOf(
                    "type" to "service_account",
                    "project_id" to "demo",
                    "client_email" to "push@demo.iam.gserviceaccount.com",
                    "private_key" to pem,
                    "token_uri" to "${google.url}/token",
                ),
            )
            val sender = FcmPushSender(GoogleServiceAccount.parse(json), baseUrl = google.url)
            val message = PushMessage("Ayşe", "“Bisiklet” hakkında yeni mesaj", "conv-1", mapOf("type" to "chat_message", "conversationId" to "conv-1"))

            assertThat(sender.send("good-token", message)).isEqualTo(PushResult.Sent)
            assertThat(sender.send("good-token", message)).isEqualTo(PushResult.Sent)
            assertThat(tokenRequests).isEqualTo(1) // the access token is reused until it nearly expires
            assertThat(sender.send("gone-token", message)).isEqualTo(PushResult.Unregistered)
            assertThat(sender.send("bad-token", message)).isEqualTo(PushResult.Unregistered)
            assertThat(sender.send("busy-token", message)).isInstanceOf(PushResult.Failed::class.java)

            val sent = google.requests.first { it.path == "/v1/projects/demo/messages:send" }
            assertThat(sent.headers["authorization"]).isEqualTo("Bearer ya29.test")
            val body = Json.parseToJsonElement(sent.text).jsonObject.getValue("message").jsonObject
            assertThat(body.getValue("token").jsonPrimitive.content).isEqualTo("good-token")
            assertThat(body.getValue("android").jsonObject.getValue("notification").jsonObject.getValue("tag").jsonPrimitive.content).isEqualTo("conv-1")
        }
    }

    @Test
    fun `metrics are off by default and need the token`() {
        serverTest { env ->
            assertThat(env.client.get("/metrics").status).isEqualTo(HttpStatusCode.NotFound)
        }
        serverTest(configure = { it.copy(metricsToken = "metrics-token-123456") }) { env ->
            env.client.get("/api/v1/listings")
            assertThat(env.client.get("/metrics").status).isEqualTo(HttpStatusCode.Unauthorized)
            assertThat(env.client.get("/metrics") { bearerAuth("wrong-token-1234567") }.status).isEqualTo(HttpStatusCode.Unauthorized)
            val text = env.client.get("/metrics") { bearerAuth("metrics-token-123456") }.bodyAsText()
            assertThat(text).contains("ktor_http_server_requests_seconds_count")
            assertThat(text).contains("route=\"/api/v1/listings\"")
            assertThat(text).contains("tezgah_outbox_pending")
            assertThat(text).contains("tezgah_reports_open")
            assertThat(text).contains("hikaricp_connections_active")
        }
    }

    @Test
    fun `the production log configuration loads cleanly`() {
        val context = LoggerContext()
        JoranConfigurator().apply { setContext(context) }.doConfigure(javaClass.getResource("/logback-json.xml"))
        val problems = context.statusManager.copyOfStatusList.filter { it.level >= Status.WARN }
        assertThat(problems.map { it.message }).isEmpty()
        context.stop()
    }
}
