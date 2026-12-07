package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.nio.file.Files

class TestEnv(val client: HttpClient, val config: AppConfig)

fun serverTest(
    configure: (AppConfig) -> AppConfig = { it },
    block: suspend ApplicationTestBuilder.(TestEnv) -> Unit,
) = testApplication {
    val dir = Files.createTempDirectory("tezgah-test")
    val config = configure(
        AppConfig(
            databasePath = dir.resolve("test.db"),
            uploadDir = dir.resolve("uploads"),
            jwtSecret = "test-secret-that-is-long-enough-for-hmac",
            authRequestsPerMinute = 1_000,
        ),
    )
    application { module(config) }
    val client = createClient {
        install(ContentNegotiation) { json(TezgahJson) }
        install(WebSockets)
    }
    block(TestEnv(client, config))
}

private var counter = 0

suspend fun HttpClient.register(name: String = "User", email: String = "user${++counter}@example.com"): AuthResponse {
    val response = post("/api/auth/register") {
        contentType(ContentType.Application.Json)
        setBody(RegisterRequest(email, "password123", name))
    }
    assertThat(response.status).isEqualTo(HttpStatusCode.Created)
    return response.body()
}

fun listingRequest(
    title: String = "Satılık bisiklet",
    description: String = "Temiz kullanılmış, bakımlı.",
    priceKurus: Long = 100_000,
    category: Category = Category.HOBBY,
    city: String = "İstanbul",
) = CreateListingRequest(title, description, priceKurus, category, ItemCondition.GOOD, city)

suspend fun HttpClient.createListing(token: String, request: CreateListingRequest = listingRequest()): ListingDto {
    val response = post("/api/listings") {
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(request)
    }
    assertThat(response.status).isEqualTo(HttpStatusCode.Created)
    return response.body()
}

suspend fun HttpClient.uploadPhoto(token: String, listingId: Long, bytes: ByteArray, fileName: String = "p.jpg"): HttpResponse =
    submitFormWithBinaryData(
        url = "/api/listings/$listingId/photos",
        formData = formData {
            append("photo", bytes, Headers.build {
                append(HttpHeaders.ContentType, "image/jpeg")
                append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
            })
        },
    ) { bearerAuth(token) }

/** Smallest byte sequences that pass the magic-number check. */
val FAKE_JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(64)
