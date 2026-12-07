package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.TezgahJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.header
import io.ktor.serialization.kotlinx.json.json
import kotlin.time.Duration.Companion.seconds

object HttpClientFactory {
    fun create(engine: HttpClientEngine, deviceName: String = "Android"): HttpClient = HttpClient(engine) {
        expectSuccess = false
        install(ContentNegotiation) { json(TezgahJson) }
        install(WebSockets) { pingIntervalMillis = 20.seconds.inWholeMilliseconds }
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            requestTimeoutMillis = 60_000
        }
        defaultRequest { header("X-Device-Name", deviceName) }
    }
}
