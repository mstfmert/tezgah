package io.github.mstfmert.tezgah.server.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.sqlite.SQLiteConfig
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection

class Db(val database: Database) {
    /** Runs [block] in a transaction on the IO dispatcher so request threads never block on SQLite. */
    suspend fun <T> query(block: JdbcTransaction.() -> T): T =
        withContext(Dispatchers.IO) { transaction(database) { block() } }

    fun blocking(block: JdbcTransaction.() -> Unit) = transaction(database) { block() }
}

object DatabaseFactory {
    fun open(path: Path): Db {
        path.parent?.let { Files.createDirectories(it) }
        val url = "jdbc:sqlite:${path.toAbsolutePath()}"
        val config = SQLiteConfig().apply {
            enforceForeignKeys(true)
            setJournalMode(SQLiteConfig.JournalMode.WAL)
            setBusyTimeout(5_000)
        }
        val database = Database.connect(
            getNewConnection = { config.createConnection(url) },
            databaseConfig = org.jetbrains.exposed.v1.core.DatabaseConfig {
                defaultIsolationLevel = Connection.TRANSACTION_SERIALIZABLE
            },
        )
        transaction(database) {
            SchemaUtils.create(Users, Listings, Photos, Favorites, Conversations, Messages)
        }
        return Db(database)
    }
}
