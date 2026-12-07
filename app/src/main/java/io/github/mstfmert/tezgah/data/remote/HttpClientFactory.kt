package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.bearerAuth
import io.ktor.serialization.kotlinx.json.json
import kotlin.time.Duration.Companion.seconds

object HttpClientFactory {
    fun create(engine: HttpClientEngine, session: SessionStore): HttpClient = HttpClient(engine) {
        expectSuccess = false
        install(ContentNegotiation) { json(TezgahJson) }
        install(WebSockets) { pingIntervalMillis = 20.seconds.inWholeMilliseconds }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 60_000
        }
        install(bearerFrom(session))
    }

    /** Adds the current session token to every request, read fresh each time. */
    private fun bearerFrom(session: SessionStore) = createClientPlugin("SessionBearer") {
        onRequest { request, _ ->
            session.current()?.let { request.bearerAuth(it.token) }
        }
    }
}
