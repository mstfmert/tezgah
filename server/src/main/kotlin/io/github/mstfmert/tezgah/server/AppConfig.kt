package io.github.mstfmert.tezgah.server

import io.github.mstfmert.tezgah.server.crypto.Keyring
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

data class AppConfig(
    val databaseUrl: String,
    val databaseUser: String? = null,
    val databasePassword: String? = null,
    val databasePoolSize: Int = 10,
    val mediaDir: Path,
    val jwtSecret: String,
    val keyring: Keyring,
    val jwtIssuer: String = "tezgah",
    val jwtAudience: String = "tezgah-app",
    val accessTokenMinutes: Long = 15,
    val refreshTokenDays: Long = 60,
    val authRequestsPerMinute: Int = 20,
    val messagesPerMinute: Int = 30,
    val listingsPerHour: Int = 20,
    val reportsPerHour: Int = 30,
    /** Builds below this version must update. Raised when an old app would break. */
    val minVersionCode: Int = 1,
    /** Version of the privacy notice users accept at sign-up; stored with each account. */
    val privacyVersion: String = "2026-12-07",
    /** Where people send privacy requests; shown in the privacy notice. */
    val privacyContact: String = "privacy@tezgah.local",
    val seedDemoData: Boolean = false,
    val runBackgroundJobs: Boolean = true,
    val clock: Clock = Clock.systemUTC(),
) {
    init {
        require(jwtSecret.length >= 32) { "JWT secret must be at least 32 characters" }
    }

    companion object {
        /**
         * Reads settings from environment variables. Without JWT_SECRET or TEZGAH_KEYS, random keys
         * are created once and kept in DATA_DIR, so local runs work out of the box and survive
         * restarts. Production sets them explicitly (from a secret manager).
         */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): AppConfig {
            val dataDir = Path.of(env["DATA_DIR"] ?: "data")
            Files.createDirectories(dataDir)
            return AppConfig(
                databaseUrl = env["DATABASE_URL"] ?: error("DATABASE_URL is not set (jdbc:postgresql://host:5432/tezgah)"),
                databaseUser = env["DATABASE_USER"],
                databasePassword = env["DATABASE_PASSWORD"],
                databasePoolSize = env["DATABASE_POOL_SIZE"]?.toIntOrNull() ?: 10,
                mediaDir = Path.of(env["MEDIA_DIR"] ?: dataDir.resolve("media").toString()),
                jwtSecret = env["JWT_SECRET"] ?: persistentSecret(dataDir.resolve("jwt.secret")) { randomKey(48) },
                keyring = Keyring.parse(env["TEZGAH_KEYS"] ?: persistentSecret(dataDir.resolve("keys.secret")) { "k1:" + randomKey(32) }),
                minVersionCode = env["MIN_VERSION_CODE"]?.toIntOrNull() ?: 1,
                privacyContact = env["PRIVACY_CONTACT"] ?: "privacy@tezgah.local",
                seedDemoData = env["SEED_DEMO"].toBoolean(),
            )
        }

        private fun randomKey(bytes: Int): String =
            Base64.getEncoder().encodeToString(ByteArray(bytes).also { SecureRandom().nextBytes(it) })

        private fun persistentSecret(file: Path, create: () -> String): String {
            if (file.exists()) return file.readText().trim()
            return create().also { file.writeText(it) }
        }
    }
}
