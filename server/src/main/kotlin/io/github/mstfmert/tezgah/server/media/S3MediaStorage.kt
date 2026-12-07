package io.github.mstfmert.tezgah.server.media

import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Where an S3-compatible bucket is and how to reach it. Works with AWS S3, Cloudflare R2 and MinIO. */
data class S3Settings(
    /** e.g. https://<account>.r2.cloudflarestorage.com, https://s3.eu-central-1.amazonaws.com or http://minio:9000 */
    val endpoint: String,
    val bucket: String,
    val region: String,
    val accessKey: String,
    val secretKey: String,
    /** Base URL the app loads photos from, usually a CDN in front of the bucket. */
    val publicBaseUrl: String,
) {
    override fun toString() = "S3Settings(endpoint=$endpoint, bucket=$bucket, region=$region, publicBaseUrl=$publicBaseUrl)"
}

/**
 * Photos in an S3-compatible bucket, served to the app straight from the bucket or a CDN. Requests
 * are signed with AWS Signature V4 by hand: it is a few lines of HMAC, and it keeps the large AWS
 * SDK out of the server.
 */
class S3MediaStorage(
    private val settings: S3Settings,
    private val clock: Clock = Clock.systemUTC(),
    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
) : MediaStorage {

    override fun put(key: String, bytes: ByteArray, contentType: String) {
        val response = send(
            "PUT",
            key,
            bytes,
            mapOf(
                "content-type" to contentType,
                // Keys are random and never reused, so a CDN and phones may keep a photo forever.
                "cache-control" to "public, max-age=31536000, immutable",
            ),
        )
        check(response.statusCode() in 200..299) { "S3 PUT $key failed: ${response.statusCode()} ${response.body().take(300)}" }
    }

    override fun delete(key: String) {
        val response = send("DELETE", key, ByteArray(0), emptyMap())
        // Deleting something already gone is fine: the outbox may retry a delete that succeeded.
        check(response.statusCode() in 200..299 || response.statusCode() == 404) { "S3 DELETE $key failed: ${response.statusCode()}" }
    }

    override fun localFile(key: String): Path? = null

    override fun url(key: String): String = settings.publicBaseUrl.trimEnd('/') + "/" + key

    private fun send(method: String, key: String, body: ByteArray, extraHeaders: Map<String, String>): HttpResponse<String> {
        require(LocalMediaStorage.KEY.matches(key)) { "Invalid media key" }
        val uri = URI.create("${settings.endpoint.trimEnd('/')}/${settings.bucket}/$key")
        val payloadHash = SigV4.hex(SigV4.sha256(body))
        val amzDate = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(clock.instant())
        val headers = extraHeaders + mapOf("x-amz-content-sha256" to payloadHash, "x-amz-date" to amzDate)
        val authorization = SigV4.authorization(
            method, uri, headers + ("host" to SigV4.hostHeader(uri)), payloadHash, amzDate,
            settings.region, "s3", settings.accessKey, settings.secretKey,
        )
        val request = HttpRequest.newBuilder(uri)
            .timeout(Duration.ofSeconds(30))
            .method(method, if (body.isEmpty()) HttpRequest.BodyPublishers.noBody() else HttpRequest.BodyPublishers.ofByteArray(body))
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .header("Authorization", authorization)
            .build()
        return http.send(request, HttpResponse.BodyHandlers.ofString())
    }
}

/** AWS Signature Version 4, header-based. https://docs.aws.amazon.com/IAM/latest/UserGuide/reference_sigv-create-signed-request.html */
object SigV4 {
    fun authorization(
        method: String,
        uri: URI,
        headers: Map<String, String>,
        payloadHash: String,
        amzDate: String,
        region: String,
        service: String,
        accessKey: String,
        secretKey: String,
    ): String {
        val date = amzDate.take(8)
        val canonicalHeaders = headers.entries
            .map { it.key.lowercase() to it.value.trim().replace(Regex("\\s+"), " ") }
            .sortedBy { it.first }
        val signedHeaders = canonicalHeaders.joinToString(";") { it.first }
        val canonicalRequest = listOf(
            method,
            canonicalPath(uri.rawPath),
            canonicalQuery(uri.rawQuery),
            canonicalHeaders.joinToString("") { "${it.first}:${it.second}\n" },
            signedHeaders,
            payloadHash,
        ).joinToString("\n")
        val scope = "$date/$region/$service/aws4_request"
        val stringToSign = "AWS4-HMAC-SHA256\n$amzDate\n$scope\n${hex(sha256(canonicalRequest.toByteArray()))}"
        var key = hmac("AWS4$secretKey".toByteArray(), date)
        key = hmac(key, region)
        key = hmac(key, service)
        key = hmac(key, "aws4_request")
        val signature = hex(hmac(key, stringToSign))
        return "AWS4-HMAC-SHA256 Credential=$accessKey/$scope, SignedHeaders=$signedHeaders, Signature=$signature"
    }

    /** The Host header Java's HTTP client will send: the port only when it isn't the scheme's default. */
    fun hostHeader(uri: URI): String =
        if (uri.port == -1 || (uri.scheme == "https" && uri.port == 443) || (uri.scheme == "http" && uri.port == 80)) uri.host else "${uri.host}:${uri.port}"

    private fun canonicalPath(rawPath: String?): String =
        (rawPath ?: "/").ifEmpty { "/" }.split('/').joinToString("/") { encode(decode(it)) }

    private fun canonicalQuery(rawQuery: String?): String =
        rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }
            .map { it.substringBefore('=') to it.substringAfter('=', "") }
            .map { encode(decode(it.first)) to encode(decode(it.second)) }
            .sortedWith(compareBy({ it.first }, { it.second }))
            .joinToString("&") { "${it.first}=${it.second}" }

    /** RFC 3986 encoding as AWS wants it: unreserved characters stay, everything else is %XX. */
    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20").replace("*", "%2A").replace("%7E", "~")

    private fun decode(value: String): String = java.net.URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8)

    fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    private fun hmac(key: ByteArray, data: String): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(data.toByteArray())

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
