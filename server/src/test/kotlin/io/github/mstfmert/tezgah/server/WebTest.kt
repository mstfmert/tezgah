package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test

class WebTest {
    @Test
    fun `assetlinks names the app and its signing certificates`() = serverTest(configure = { it.copy(androidCertFingerprints = listOf("AA:BB")) }) { env ->
        val response = env.client.get("/.well-known/assetlinks.json")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        val target = Json.parseToJsonElement(response.bodyAsText()).jsonArray.single().jsonObject.getValue("target").jsonObject
        assertThat(target.getValue("package_name").jsonPrimitive.content).isEqualTo("io.github.mstfmert.tezgah")
        assertThat(target.getValue("sha256_cert_fingerprints").jsonArray.map { it.jsonPrimitive.content }).containsExactly("AA:BB")
    }

    @Test
    fun `assetlinks is empty until fingerprints are configured`() = serverTest { env ->
        assertThat(env.client.get("/.well-known/assetlinks.json").bodyAsText()).isEqualTo("[]")
    }

    @Test
    fun `a shared listing link gets a preview page with escaped text`() = serverTest(configure = { it.copy(publicUrl = "https://tezgah.example") }) { env ->
        val seller = env.register("Ayşe")
        val listing = env.createListing(seller.token, listingRequest(title = "Bisiklet <b>temiz</b>", description = "Az kullanıldı & bakımlı."))
        env.client.uploadPhoto(seller.token, listing.id, jpeg())

        val response = env.client.get("/listing/${listing.id}")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        val html = response.bodyAsText()
        assertThat(html).contains("<meta property=\"og:title\" content=\"Bisiklet &lt;b&gt;temiz&lt;/b&gt; – ")
        assertThat(html).contains("<meta property=\"og:url\" content=\"https://tezgah.example/listing/${listing.id}\">")
        assertThat(html).contains("<meta property=\"og:image\" content=\"https://tezgah.example/media/")
        assertThat(html).contains("Az kullanıldı &amp; bakımlı.")
        assertThat(html).doesNotContain("<b>temiz</b>")
        // The seller's name stays in the app.
        assertThat(html).doesNotContain("Ayşe")
        assertThat(response.headers["Content-Security-Policy"]).startsWith("default-src 'none'")
    }

    @Test
    fun `unknown, malformed and deleted listings are a 404 page`() = serverTest { env ->
        val seller = env.register()
        val listing = env.createListing(seller.token)
        env.client.delete("/api/v1/listings/${listing.id}") { bearerAuth(seller.token) }

        for (path in listOf("/listing/${listing.id}", "/listing/not-an-id", "/listing/0192f1a0-0000-7000-8000-000000000000")) {
            val response = env.client.get(path)
            assertThat(response.status).isEqualTo(HttpStatusCode.NotFound)
            assertThat(response.bodyAsText()).contains("İlan bulunamadı")
        }
    }
}
