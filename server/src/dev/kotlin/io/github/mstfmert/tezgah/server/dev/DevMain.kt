package io.github.mstfmert.tezgah.server.dev

import io.github.mstfmert.tezgah.server.AppConfig
import io.github.mstfmert.tezgah.server.module
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.nio.file.Files
import java.nio.file.Path

/**
 * Local development entry point: starts PostgreSQL from embedded binaries (data kept in
 * data/postgres, port 54329), then the server against it. Production runs [io.github.mstfmert.tezgah.server.main]
 * with DATABASE_URL pointing at a real PostgreSQL.
 */
fun main() {
    val dataDir = Path.of(System.getenv("DATA_DIR") ?: "data")
    val pgDir = dataDir.resolve("postgres")
    Files.createDirectories(pgDir)
    val postgres = EmbeddedPostgres.builder()
        .setDataDirectory(pgDir)
        .setCleanDataDirectory(false)
        .setPort(54329)
        // Independent of the machine's locale (initdb rejects some non-English Windows locale names).
        .setLocaleConfig("locale", "C")
        .start()
    Runtime.getRuntime().addShutdownHook(Thread { postgres.close() })
    postgres.postgresDatabase.connection.use { c ->
        val exists = c.prepareStatement("SELECT 1 FROM pg_database WHERE datname = 'tezgah'").executeQuery().next()
        if (!exists) c.createStatement().execute("CREATE DATABASE tezgah")
    }

    val env = System.getenv() + mapOf(
        "DATABASE_URL" to postgres.getJdbcUrl("postgres", "tezgah"),
        "DATABASE_USER" to "postgres",
    )
    val config = AppConfig.fromEnvironment(env)
    val port = System.getenv("PORT")?.toIntOrNull() ?: 8080
    embeddedServer(Netty, port = port, host = "0.0.0.0") { module(config) }.start(wait = true)
}
