package io.github.mstfmert.tezgah.server

import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.Base64
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

data class AppConfig(
    val databasePath: Path,
    val uploadDir: Path,
    val jwtSecret: String,
    val jwtIssuer: String = "tezgah",
    val jwtAudience: String = "tezgah-app",
    val tokenLifetimeDays: Long = 30,
    val authRequestsPerMinute: Int = 20,
    val seedDemoData: Boolean = false,
) {
    init {
        require(jwtSecret.length >= 32) { "JWT secret must be at least 32 characters" }
    }

    companion object {
        /**
         * Reads settings from environment variables. Without JWT_SECRET a random secret is created
         * once and kept in the data directory, so local runs work out of the box and tokens survive
         * restarts. Production sets JWT_SECRET explicitly.
         */
        fun fromEnvironment(env: Map<String, String> = System.getenv()): AppConfig {
            val dataDir = Path.of(env["DATA_DIR"] ?: "data")
            Files.createDirectories(dataDir)
            return AppConfig(
                databasePath = dataDir.resolve("tezgah.db"),
                uploadDir = dataDir.resolve("uploads"),
                jwtSecret = env["JWT_SECRET"] ?: persistentSecret(dataDir.resolve("jwt.secret")),
                seedDemoData = env["SEED_DEMO"].toBoolean(),
            )
        }

        private fun persistentSecret(file: Path): String {
            if (file.exists()) return file.readText().trim()
            val bytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).also { file.writeText(it) }
        }
    }
}
