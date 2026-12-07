package io.github.mstfmert.tezgah.server.db

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.flywaydb.core.Flyway
import java.io.Closeable
import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet
import java.sql.Statement
import java.sql.Timestamp
import java.time.Instant
import java.util.UUID

/**
 * PostgreSQL access with plain SQL. Queries are explicit and reviewable (no ORM guessing at joins),
 * every value is a bound parameter, and each block runs in one transaction on the IO dispatcher.
 */
class Database private constructor(private val dataSource: HikariDataSource) : Closeable {

    suspend fun <T> tx(block: Tx.() -> T): T = withContext(Dispatchers.IO) { transaction(readOnly = false, block) }

    suspend fun <T> read(block: Tx.() -> T): T = withContext(Dispatchers.IO) { transaction(readOnly = true, block) }

    /** Blocking variant for startup code and background workers that already run off the main thread. */
    fun <T> blockingTx(block: Tx.() -> T): T = transaction(readOnly = false, block)

    private fun <T> transaction(readOnly: Boolean, block: Tx.() -> T): T =
        dataSource.connection.use { connection ->
            connection.autoCommit = false
            connection.isReadOnly = readOnly
            try {
                Tx(connection).block().also { connection.commit() }
            } catch (e: Throwable) {
                connection.rollback()
                throw e
            } finally {
                connection.isReadOnly = false
            }
        }

    /** Connection pool gauges (active, idle, waiting, timeouts) for the metrics endpoint. */
    fun bindMetrics(registry: io.micrometer.core.instrument.MeterRegistry) {
        dataSource.metricRegistry = registry
    }

    override fun close() = dataSource.close()

    companion object {
        fun connect(url: String, user: String?, password: String?, poolSize: Int): Database {
            val config = HikariConfig().apply {
                jdbcUrl = url
                user?.let { username = it }
                password?.let { this.password = it }
                maximumPoolSize = poolSize
                poolName = "tezgah"
                // Fail fast instead of piling up requests when the database is unreachable.
                connectionTimeout = 5_000
                addDataSourceProperty("reWriteBatchedInserts", "true")
                addDataSourceProperty("ApplicationName", "tezgah-server")
            }
            val dataSource = HikariDataSource(config)
            Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate()
            return Database(dataSource)
        }
    }
}

class Tx(val connection: Connection) {
    fun <T> query(sql: String, vararg params: Any?, map: (ResultSet) -> T): List<T> =
        prepare(sql, params).use { statement ->
            statement.executeQuery().use { rs ->
                buildList { while (rs.next()) add(map(rs)) }
            }
        }

    fun <T> queryOne(sql: String, vararg params: Any?, map: (ResultSet) -> T): T? = query(sql, *params, map = map).firstOrNull()

    fun update(sql: String, vararg params: Any?): Int = prepare(sql, params).use { it.executeUpdate() }

    fun exists(sql: String, vararg params: Any?): Boolean = queryOne(sql, *params) { true } ?: false

    private fun prepare(sql: String, params: Array<out Any?>): PreparedStatement {
        val statement = connection.prepareStatement(sql, Statement.NO_GENERATED_KEYS)
        try {
            params.forEachIndexed { index, value -> bind(statement, index + 1, value) }
        } catch (e: Throwable) {
            statement.close()
            throw e
        }
        return statement
    }

    private fun bind(statement: PreparedStatement, index: Int, value: Any?) {
        when (value) {
            null -> statement.setNull(index, java.sql.Types.NULL)
            is UUID -> statement.setObject(index, value)
            is String -> statement.setString(index, value)
            is Long -> statement.setLong(index, value)
            is Int -> statement.setInt(index, value)
            is Boolean -> statement.setBoolean(index, value)
            is ByteArray -> statement.setBytes(index, value)
            is Instant -> statement.setTimestamp(index, Timestamp.from(value))
            is Enum<*> -> statement.setString(index, value.name)
            is SqlArray -> statement.setArray(index, connection.createArrayOf(value.type, value.values.toTypedArray()))
            else -> error("Unsupported SQL parameter type ${value::class}")
        }
    }
}

/** A Postgres array parameter, e.g. `SqlArray("uuid", ids)` for `= ANY(?)`. */
class SqlArray(val type: String, val values: Collection<Any>)

fun ResultSet.uuid(column: String): UUID = getObject(column, UUID::class.java)
fun ResultSet.uuidOrNull(column: String): UUID? = getObject(column, UUID::class.java)
fun ResultSet.millis(column: String): Long = getTimestamp(column).time
fun ResultSet.millisOrNull(column: String): Long? = getTimestamp(column)?.time
fun ResultSet.stringArray(column: String): List<String> =
    (getArray(column)?.array as? Array<*>)?.map { it.toString() } ?: emptyList()

/** True when a statement failed on a unique constraint, e.g. a concurrent duplicate insert. */
fun java.sql.SQLException.isUniqueViolation(): Boolean = sqlState == "23505"
