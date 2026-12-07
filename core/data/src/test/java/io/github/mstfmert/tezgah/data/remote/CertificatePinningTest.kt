package io.github.mstfmert.tezgah.data.remote

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.data.session.InMemorySessionStore
import io.github.mstfmert.tezgah.respondText
import mockwebserver3.MockWebServer
import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import javax.net.ssl.SSLPeerUnverifiedException

class CertificatePinningTest {
    private val server = MockWebServer()
    private val loopback = InetAddress.getByName("127.0.0.1")
    private lateinit var serverCertificate: HeldCertificate
    private lateinit var trusted: HandshakeCertificates

    @Before
    fun startHttps() {
        // One address only: with both ::1 and 127.0.0.1 OkHttp would try the other route after the pin failure.
        server.start(loopback, 0)
        // The device trusts this certificate, the way it would trust one from a user-installed CA.
        serverCertificate = HeldCertificate.Builder().addSubjectAlternativeName(server.hostName).build()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(serverCertificate).build().sslSocketFactory())
        trusted = HandshakeCertificates.Builder().addTrustedCertificate(serverCertificate.certificate).build()
        server.enqueue(respondText("ok", 200))
    }

    @After
    fun stop() = server.close()

    private fun client(pins: List<String>): OkHttpClient {
        val pinner = HttpClientFactory.pinnerFor(server.url("/").toString(), pins)
        val tokens = TokenManager(InMemorySessionStore(), refresher = { error("no refresh in this test") })
        return HttpClientFactory.okHttp(tokens = { tokens }, pinner = pinner)
            .newBuilder()
            .sslSocketFactory(trusted.sslSocketFactory(), trusted.trustManager)
            .dns { listOf(loopback) }
            .build()
    }

    private fun OkHttpClient.get() = newCall(Request.Builder().url(server.url("/api/v1/config")).build()).execute().use { it.code }

    @Test
    fun `the API connects when the server's key is one of the pins`() {
        val backup = CertificatePinner.pin(HeldCertificate.Builder().build().certificate)
        assertThat(client(listOf(CertificatePinner.pin(serverCertificate.certificate), backup)).get()).isEqualTo(200)
    }

    @Test
    fun `a trusted certificate with any other key is refused`() {
        val others = List(2) { CertificatePinner.pin(HeldCertificate.Builder().build().certificate) }
        assertThrows(SSLPeerUnverifiedException::class.java) { client(others).get() }
    }

    @Test
    fun `nothing is pinned over plain http or without pins`() {
        assertThat(HttpClientFactory.pinnerFor("http://10.0.2.2:8080", listOf("sha256/AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="))).isNull()
        assertThat(HttpClientFactory.pinnerFor("https://api.tezgah.example", emptyList())).isNull()
        assertThat(client(emptyList()).get()).isEqualTo(200)
    }
}
