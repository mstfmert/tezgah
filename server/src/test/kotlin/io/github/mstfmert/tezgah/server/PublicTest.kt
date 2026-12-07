package io.github.mstfmert.tezgah.server

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.AppConfigDto
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.DefaultCatalog
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import org.junit.Test

class PublicTest {
    @Test
    fun `config tells the app the minimum version and catalog version`() = serverTest(configure = { it.copy(minVersionCode = 7) }) { env ->
        val config = env.client.get("/api/v1/config").body<AppConfigDto>()
        assertThat(config.minVersionCode).isEqualTo(7)
        assertThat(config.catalogVersion).isEqualTo(DefaultCatalog.VERSION)
    }

    @Test
    fun `catalog is served with an etag and revalidates with 304`() = serverTest { env ->
        val response = env.client.get("/api/v1/catalog")
        assertThat(response.body<CatalogDto>().topLevel()).hasSize(13)
        val etag = response.headers[HttpHeaders.ETag]!!
        val again = env.client.get("/api/v1/catalog") { header(HttpHeaders.IfNoneMatch, etag) }
        assertThat(again.status).isEqualTo(HttpStatusCode.NotModified)
    }

    @Test
    fun `privacy notice and security headers`() = serverTest { env ->
        val privacy = env.client.get("/legal/privacy")
        assertThat(privacy.bodyAsText()).contains("KVKK")
        assertThat(privacy.headers["X-Content-Type-Options"]).isEqualTo("nosniff")
        val health = env.client.get("/health") { header(HttpHeaders.XRequestId, "client-request-1234") }
        assertThat(health.bodyAsText()).isEqualTo("ok")
        assertThat(health.headers[HttpHeaders.XRequestId]).isEqualTo("client-request-1234")
        assertThat(env.client.get("/health").headers[HttpHeaders.XRequestId]).hasLength(36)
    }

    @Test
    fun `demo data is valid and seeded once`() = serverTest(configure = { it.copy(seedDemoData = true) }) { env ->
        env.client.get("/health") // the application (and the seed) starts with the first request
        val count = env.services.db.read { queryOne("SELECT count(*) FROM listings") { it.getInt(1) } }
        assertThat(count).isEqualTo(31)
        val photos = env.services.db.read { queryOne("SELECT count(*) FROM photos") { it.getInt(1) } }
        assertThat(photos).isEqualTo(31)
        DemoSeed(env.services).seedIfEmpty()
        assertThat(env.services.db.read { queryOne("SELECT count(*) FROM listings") { it.getInt(1) } }).isEqualTo(31)
    }
}
