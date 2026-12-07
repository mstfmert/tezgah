package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.server.crypto.Keyring
import io.github.mstfmert.tezgah.shared.AuthResponse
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
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.flywaydb.core.Flyway
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.imageio.ImageIO
import kotlin.time.Duration

/**
 * One real PostgreSQL per test run (embedded binaries, no Docker). The schema is migrated once into
 * a template database, and every test gets a fresh copy of it, which takes milliseconds.
 */
object TestDatabase {
    private val counter = AtomicInteger()

    private val postgres: EmbeddedPostgres by lazy {
        EmbeddedPostgres.builder()
            // The C locale keeps initdb independent of the machine's language settings (it fails on some
            // non-English Windows locales). Turkish lower-casing and folding happen in Kotlin anyway.
            .setLocaleConfig("locale", "C")
            .start().also { pg -> Runtime.getRuntime().addShutdownHook(Thread { pg.close() }) }
    }

    private val template: String by lazy {
        postgres.postgresDatabase.connection.use { it.createStatement().execute("CREATE DATABASE tezgah_template") }
        Flyway.configure().dataSource(postgres.getJdbcUrl("postgres", "tezgah_template"), "postgres", null)
            .locations("classpath:db/migration").load().migrate()
        "tezgah_template"
    }

    fun fresh(): String {
        val name = "test_${counter.incrementAndGet()}"
        val source = template
        postgres.postgresDatabase.connection.use { it.createStatement().execute("CREATE DATABASE $name TEMPLATE $source") }
        return postgres.getJdbcUrl("postgres", name)
    }
}

/** A clock tests can move forward, e.g. to expire tokens or age an account. */
class TestClock(start: Long = 1_780_000_000_000) : Clock() {
    private val now = AtomicLong(start)
    fun advance(duration: Duration) { now.addAndGet(duration.inWholeMilliseconds) }
    override fun millis(): Long = now.get()
    override fun instant(): Instant = Instant.ofEpochMilli(millis())
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun withZone(zone: ZoneId): Clock = this
}

class TestEnv(val client: HttpClient, val config: AppConfig, val services: Services, val clock: TestClock)

fun testConfig(clock: TestClock = TestClock()): AppConfig = AppConfig(
    databaseUrl = TestDatabase.fresh(),
    databaseUser = "postgres",
    databasePoolSize = 4,
    mediaDir = Files.createTempDirectory("tezgah-media"),
    jwtSecret = "test-secret-that-is-long-enough-for-hmac",
    keyring = Keyring.random(),
    authRequestsPerMinute = 1_000,
    messagesPerMinute = 1_000,
    listingsPerHour = 1_000,
    reportsPerHour = 1_000,
    runBackgroundJobs = false,
    clock = clock,
)

fun serverTest(
    configure: (AppConfig) -> AppConfig = { it },
    block: suspend ApplicationTestBuilder.(TestEnv) -> Unit,
) = testApplication {
    val clock = TestClock()
    val config = configure(testConfig(clock))
    val services = Services(config)
    application { module(config, services) }
    val client = createClient {
        install(ContentNegotiation) { json(TezgahJson) }
        install(WebSockets)
    }
    block(TestEnv(client, config, services, clock))
}

private val emails = AtomicInteger()

/** A user whose account is already a few days old, so new-account limits don't apply. */
suspend fun TestEnv.register(name: String = "User", email: String = "user${emails.incrementAndGet()}@example.com", aged: Boolean = true): AuthResponse {
    val response = client.post("/api/v1/auth/register") {
        contentType(ContentType.Application.Json)
        setBody(RegisterRequest(email, "password123", name, acceptedPrivacyNotice = true))
    }
    assertThat(response.status).isEqualTo(HttpStatusCode.Created)
    val auth = response.body<AuthResponse>()
    if (aged) services.db.tx { update("UPDATE users SET created_at = created_at - interval '3 days' WHERE id = ?::uuid", auth.user.id) }
    return auth
}

val AuthResponse.token: String get() = tokens.accessToken

fun listingRequest(
    title: String = "Satılık dağ bisikleti",
    description: String = "Temiz kullanılmış, bakımlı.",
    priceKurus: Long = 100_000,
    categoryId: String = "sports.bikes",
    city: String = "İstanbul",
    district: String = "Kadıköy",
    attributes: Map<String, String> = mapOf("bike_type" to "mountain"),
) = CreateListingRequest(title, description, priceKurus, categoryId, ItemCondition.GOOD, city, district, attributes = attributes)

suspend fun TestEnv.createListing(token: String, request: CreateListingRequest = listingRequest()): ListingDto {
    val response = client.post("/api/v1/listings") {
        bearerAuth(token)
        contentType(ContentType.Application.Json)
        setBody(request)
    }
    assertThat(response.status).isEqualTo(HttpStatusCode.Created)
    return response.body()
}

suspend fun HttpClient.uploadPhoto(token: String, listingId: String, bytes: ByteArray, fileName: String = "p.jpg"): HttpResponse =
    submitFormWithBinaryData(
        url = "/api/v1/listings/$listingId/photos",
        formData = formData {
            append("photo", bytes, Headers.build {
                append(HttpHeaders.ContentType, "image/jpeg")
                append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
            })
        },
    ) { bearerAuth(token) }

fun jpeg(width: Int = 800, height: Int = 600, color: Color = Color(0x3366CC)): ByteArray {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = color
    g.fillRect(0, 0, width, height)
    g.color = Color.WHITE
    g.fillRect(width / 4, height / 4, width / 2, height / 2)
    g.dispose()
    return ByteArrayOutputStream().use { ImageIO.write(image, "jpg", it); it.toByteArray() }
}
