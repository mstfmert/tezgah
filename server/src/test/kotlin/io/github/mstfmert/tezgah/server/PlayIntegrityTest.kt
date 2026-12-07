package io.github.mstfmert.tezgah.server

import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.server.auth.IntegrityRefusal
import io.github.mstfmert.tezgah.server.auth.PlayIntegrityCheck
import io.github.mstfmert.tezgah.server.auth.judgeVerdict
import io.github.mstfmert.tezgah.server.push.GoogleServiceAccount
import io.github.mstfmert.tezgah.shared.IntegrityRequest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.net.URLDecoder
import java.security.KeyPairGenerator
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class PlayIntegrityTest {
    private val pkg = "io.github.mstfmert.tezgah"
    private val hash = IntegrityRequest.phoneCode("05321234567")
    private val now = 1_780_000_000_000

    private fun verdict(
        packageName: String = pkg,
        requestHash: String = hash,
        timestamp: Long = now - 10_000,
        app: String = "PLAY_RECOGNIZED",
        device: List<String> = listOf("MEETS_DEVICE_INTEGRITY"),
    ): String = """
        {"requestDetails":{"requestPackageName":"$packageName","requestHash":"$requestHash","timestampMillis":"$timestamp"},
         "appIntegrity":{"appRecognitionVerdict":"$app","packageName":"$packageName"},
         "deviceIntegrity":{"deviceRecognitionVerdict":[${device.joinToString(",") { "\"$it\"" }}]},
         "accountDetails":{"appLicensingVerdict":"LICENSED"}}
    """.trimIndent()

    private fun judge(json: String) = judgeVerdict(Json.parseToJsonElement(json) as JsonObject, pkg, hash, now, maxAgeMs = 300_000)

    @Test
    fun `a genuine app on a trusted device, for this request, passes`() {
        assertThat(judge(verdict())).isNull()
        assertThat(judge(verdict(device = listOf("MEETS_BASIC_INTEGRITY", "MEETS_STRONG_INTEGRITY")))).isNull()
    }

    @Test
    fun `every part of the verdict is checked`() {
        assertThat(judge(verdict(packageName = "com.example.clone"))).isEqualTo(IntegrityRefusal.WRONG_PACKAGE)
        assertThat(judge(verdict(requestHash = IntegrityRequest.phoneCode("05329998877")))).isEqualTo(IntegrityRefusal.WRONG_REQUEST)
        assertThat(judge(verdict(timestamp = now - 600_000))).isEqualTo(IntegrityRefusal.STALE)
        assertThat(judge(verdict(app = "UNRECOGNIZED_VERSION"))).isEqualTo(IntegrityRefusal.UNRECOGNIZED_APP)
        // An emulator or rooted phone only meets basic integrity.
        assertThat(judge(verdict(device = listOf("MEETS_BASIC_INTEGRITY")))).isEqualTo(IntegrityRefusal.DEVICE_NOT_TRUSTED)
        assertThat(judge(verdict(device = emptyList()))).isEqualTo(IntegrityRefusal.DEVICE_NOT_TRUSTED)
        assertThat(judge("{}")).isEqualTo(IntegrityRefusal.DECODE_FAILED)
    }

    @Test
    fun `tokens are decoded with Google as the service account, and failures refuse`() {
        val keys = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        FakeHttp { request ->
            when {
                request.path == "/token" -> {
                    val assertion = URLDecoder.decode(request.text.substringAfter("assertion="), Charsets.UTF_8)
                    val jwt = JWT.require(Algorithm.RSA256(keys.public as RSAPublicKey, null)).build().verify(assertion)
                    check(jwt.getClaim("scope").asString() == "https://www.googleapis.com/auth/playintegrity")
                    200 to """{"access_token":"ya29.test","expires_in":3600,"token_type":"Bearer"}"""
                }

                request.text.contains("forged") -> 400 to """{"error":{"status":"INVALID_ARGUMENT"}}"""

                request.text.contains("outage") -> 503 to "unavailable"

                else -> 200 to """{"tokenPayloadExternal":${verdict(timestamp = System.currentTimeMillis())}}"""
            }
        }.use { google ->
            val pem = "-----BEGIN PRIVATE KEY-----\n" + Base64.getMimeEncoder().encodeToString(keys.private.encoded) + "\n-----END PRIVATE KEY-----\n"
            val account = Json.encodeToString(
                mapOf(
                    "type" to "service_account",
                    "project_id" to "demo",
                    "client_email" to "integrity@demo.iam.gserviceaccount.com",
                    "private_key" to pem,
                    "token_uri" to "${google.url}/token",
                ),
            )
            val check = PlayIntegrityCheck(GoogleServiceAccount.parse(account), pkg, baseUrl = google.url)

            runBlocking {
                assertThat(check.allows("good-token", hash)).isTrue()
                assertThat(check.allows("good-token", IntegrityRequest.phoneCode("05329998877"))).isFalse()
                assertThat(check.allows(null, hash)).isFalse()
                assertThat(check.allows("forged", hash)).isFalse()
                assertThat(check.allows("outage", hash)).isFalse()
            }

            val decode = google.requests.first { it.path == "/v1/$pkg:decodeIntegrityToken" }
            assertThat(decode.headers["authorization"]).isEqualTo("Bearer ya29.test")
            assertThat(Json.parseToJsonElement(decode.text).jsonObject.getValue("integrity_token").jsonPrimitive.content).isEqualTo("good-token")
        }
    }
}
