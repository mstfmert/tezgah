package io.github.mstfmert.tezgah.server

import io.github.mstfmert.tezgah.server.db.Database
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.metrics.micrometer.MicrometerMetrics
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.micrometer.core.instrument.Gauge
import io.micrometer.prometheusmetrics.PrometheusConfig
import io.micrometer.prometheusmetrics.PrometheusMeterRegistry
import java.security.MessageDigest

/**
 * Prometheus metrics: request rates and latencies per route, JVM and connection pool health, and
 * a few business gauges that should page someone when they grow (outbox backlog, report queue).
 * The endpoint needs a bearer token, and is off without one, so it can't leak from a public port.
 */
class Metrics(private val db: Database) {
    val registry = PrometheusMeterRegistry(PrometheusConfig.DEFAULT)

    init {
        db.bindMetrics(registry)
        gauge("tezgah_outbox_pending", "Side effects waiting to run", "SELECT count(*) FROM outbox")
        gauge("tezgah_outbox_failing", "Side effects that failed at least once", "SELECT count(*) FROM outbox WHERE attempts > 0")
        gauge("tezgah_reports_open", "Reports no moderator has closed", "SELECT count(*) FROM reports WHERE resolved_at IS NULL")
        gauge("tezgah_takedowns_open", "Takedown notices waiting for a decision", "SELECT count(*) FROM takedown_requests WHERE resolved_at IS NULL")
        gauge("tezgah_listings_active", "Listings in the feed", "SELECT count(*) FROM listings WHERE status = 'ACTIVE' AND deleted_at IS NULL")
    }

    private fun gauge(name: String, description: String, sql: String) {
        Gauge.builder(name) { runCatching { db.blockingTx { queryOne(sql) { it.getLong(1) } } ?: 0L }.getOrDefault(-1L).toDouble() }
            .description(description)
            .register(registry)
    }

    fun install(app: Application) {
        app.install(MicrometerMetrics) {
            registry = this@Metrics.registry
            // Route templates ("/api/v1/listings/{id}"), never raw paths, so ids don't explode the series count.
            distinctNotRegisteredRoutes = false
        }
    }
}

fun Route.metricsRoute(metrics: Metrics, token: String?) {
    get("/metrics") {
        if (token == null) return@get call.respond(HttpStatusCode.NotFound)
        val given = call.request.headers["Authorization"]?.removePrefix("Bearer ")?.trim().orEmpty()
        if (!MessageDigest.isEqual(given.toByteArray(), token.toByteArray())) return@get call.respond(HttpStatusCode.Unauthorized)
        call.respondText(metrics.registry.scrape(), ContentType.parse("text/plain; version=0.0.4; charset=utf-8"))
    }
}
