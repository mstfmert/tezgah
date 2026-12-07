package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.shared.TezgahJson
import okhttp3.Dispatcher
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.Duration

/** Builds the app's single OkHttp client and the Retrofit API on top of it. */
object HttpClientFactory {
    private const val CONNECT_TIMEOUT_S = 10L
    private const val CALL_TIMEOUT_S = 60L
    private const val PING_INTERVAL_S = 20L

    fun okHttp(tokens: () -> TokenManager, deviceName: String = "Android", logging: Boolean = false): OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(CONNECT_TIMEOUT_S))
            .callTimeout(Duration.ofSeconds(CALL_TIMEOUT_S))
            // Keeps the chat WebSocket alive through NATs and notices a dead connection.
            .pingInterval(Duration.ofSeconds(PING_INTERVAL_S))
            .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("X-Device-Name", deviceName).build()) }
            .addInterceptor(AuthInterceptor(tokens))
            .authenticator(TokenAuthenticator(tokens))
            .apply {
                if (logging) {
                    addInterceptor(
                        HttpLoggingInterceptor().apply {
                            level = HttpLoggingInterceptor.Level.BASIC
                            redactHeader("Authorization")
                        },
                    )
                }
            }
            .build()

    fun service(client: OkHttpClient, baseUrl: String): TezgahService = Retrofit.Builder()
        .baseUrl(baseUrl.trimEnd('/') + "/api/v1/")
        .client(client)
        .addConverterFactory(TezgahJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(TezgahService::class.java)

    fun api(client: OkHttpClient, baseUrl: String, reconnectDelayMs: Long = 1_000): TezgahApi = RetrofitTezgahApi(
        service = service(client, baseUrl),
        // Calls waiting for a refreshed token hold OkHttp's per-host slots (5 by default); the refresh
        // itself gets its own dispatcher so it can never queue behind them.
        refreshService = service(client.newBuilder().dispatcher(Dispatcher()).build(), baseUrl),
        client = client,
        baseUrl = baseUrl,
        reconnectDelayMs = reconnectDelayMs,
    )
}
