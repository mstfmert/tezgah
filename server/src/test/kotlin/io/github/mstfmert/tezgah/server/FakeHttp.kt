package io.github.mstfmert.tezgah.server

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

/** A tiny HTTP server standing in for S3, Google OAuth or FCM in tests. */
class FakeHttp(private val answer: (Request) -> Pair<Int, String>) : AutoCloseable {
    class Request(val method: String, val path: String, val headers: Map<String, String>, val body: ByteArray) {
        val text get() = String(body)
    }

    val requests = CopyOnWriteArrayList<Request>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val request = Request(
                exchange.requestMethod,
                exchange.requestURI.rawPath,
                exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString(",") },
                exchange.requestBody.readBytes(),
            )
            requests += request
            val (status, body) = answer(request)
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            if (bytes.isNotEmpty()) exchange.responseBody.use { it.write(bytes) }
            exchange.close()
        }
        start()
    }

    val url = "http://127.0.0.1:${server.address.port}"

    override fun close() = server.stop(0)
}
