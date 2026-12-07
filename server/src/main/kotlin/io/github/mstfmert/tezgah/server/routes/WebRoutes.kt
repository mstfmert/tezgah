package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.AppConfig
import io.github.mstfmert.tezgah.server.Ids
import io.github.mstfmert.tezgah.server.db.Database
import io.github.mstfmert.tezgah.server.db.Listings
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.Money
import io.ktor.http.CacheControl
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.response.cacheControl
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

const val ANDROID_PACKAGE = "io.github.mstfmert.tezgah"
private const val PLAY_URL = "https://play.google.com/store/apps/details?id=$ANDROID_PACKAGE"
private const val DESCRIPTION_PREVIEW = 160

/**
 * The web side of shared links. A listing link opens the app when it is installed (Android checks
 * assetlinks.json to trust it); anyone else, and chat apps building a preview, get a small page.
 */
fun Route.webRoutes(config: AppConfig, db: Database, listings: Listings) {
    get("/.well-known/assetlinks.json") {
        val statements = buildJsonArray {
            if (config.androidCertFingerprints.isNotEmpty()) {
                addJsonObject {
                    putJsonArray("relation") { add("delegate_permission/common.handle_all_urls") }
                    putJsonObject("target") {
                        put("namespace", "android_app")
                        put("package_name", ANDROID_PACKAGE)
                        putJsonArray("sha256_cert_fingerprints") { config.androidCertFingerprints.forEach { add(it) } }
                    }
                }
            }
        }
        call.response.cacheControl(CacheControl.MaxAge(maxAgeSeconds = 3600))
        call.respondText(statements.toString(), ContentType.Application.Json)
    }

    get("/listing/{id}") {
        // Only what anyone may see: no viewer, so listings under review or removed stay hidden.
        val listing = Ids.parse(call.parameters["id"])
            ?.let { id -> db.read { listings.get(this, id, viewerId = null) } }
            ?.takeIf { it.status != ListingStatus.REMOVED }
        call.response.header("Content-Security-Policy", "default-src 'none'; img-src 'self' https: data:; style-src 'unsafe-inline'")
        if (listing == null) {
            call.respondText(notFoundPage(), HTML, HttpStatusCode.NotFound)
        } else {
            call.response.cacheControl(CacheControl.MaxAge(maxAgeSeconds = 300))
            call.respondText(listingPage(listing, call.baseUrl(config)), HTML)
        }
    }
}

private fun ApplicationCall.baseUrl(config: AppConfig): String = config.publicUrl ?: request.origin.let { origin ->
    val defaultPort = (origin.scheme == "http" && origin.serverPort == 80) || (origin.scheme == "https" && origin.serverPort == 443)
    "${origin.scheme}://${origin.serverHost}" + if (defaultPort) "" else ":${origin.serverPort}"
}

private fun absolute(url: String, base: String) = if (url.startsWith("http://") || url.startsWith("https://")) url else base + url

internal fun listingPage(listing: ListingDto, base: String): String {
    val price = Money.format(listing.priceKurus)
    val place = listOf(listing.district, listing.city).filter { it.isNotBlank() }.joinToString(", ")
    val summary = listOf(price, place).filter { it.isNotBlank() }.joinToString(" · ")
    val description = listing.description.replace(Regex("\\s+"), " ").take(DESCRIPTION_PREVIEW)
    val photo = listing.photos.firstOrNull()?.let { absolute(it.url, base) }
    val url = "$base/listing/${listing.id}"
    val sold = listing.status == ListingStatus.SOLD
    val ogDescription = listOf(place, description).filter { it.isNotBlank() }.joinToString(" · ")
    val image = photo?.let {
        """
<meta property="og:image" content="${escape(it)}">
<meta name="twitter:card" content="summary_large_image">"""
    }.orEmpty()
    val head = """
<meta name="description" content="${escape(description)}">
<link rel="canonical" href="${escape(url)}">
<meta property="og:type" content="product">
<meta property="og:site_name" content="Tezgah">
<meta property="og:title" content="${escape("${listing.title} – $price")}">
<meta property="og:description" content="${escape(ogDescription)}">
<meta property="og:url" content="${escape(url)}">$image
<style>$LISTING_CSS</style>"""
    val body = buildString {
        if (photo != null) append("""<img class="cover" src="${escape(photo)}" alt="">""")
        append("<h1>${escape(listing.title)}</h1>")
        if (sold) append("""<p><span class="badge">Satıldı</span></p>""")
        append("""<p class="price">${escape(price)}</p>""")
        if (place.isNotBlank()) append("""<p class="muted">${escape(place)}</p>""")
        append("<p>${escape(listing.description)}</p>")
        append("""<a class="open" href="$PLAY_URL">Tezgah uygulamasında aç</a>""")
        append("""<p class="muted">Satıcıyla yalnızca uygulama içinden, telefon numaranız görünmeden yazışabilirsiniz.</p>""")
    }
    return page("${listing.title} – $summary", body, head)
}

private val LISTING_CSS = listOf(
    "img.cover{width:100%;border-radius:16px;aspect-ratio:4/3;object-fit:cover}",
    ".price{font-size:1.4rem;font-weight:700}",
    ".badge{display:inline-block;padding:2px 10px;border-radius:99px;background:#1d1b20;color:#fff;font-size:.85rem}",
    "a.open{display:block;text-align:center;padding:14px;border-radius:99px;background:#e8572a;color:#fff;",
    "text-decoration:none;font-weight:600;margin-top:24px}",
).joinToString("")

private fun notFoundPage() = page(
    "İlan bulunamadı",
    """<h1>İlan bulunamadı</h1><p class="muted">Bu ilan kaldırılmış ya da hiç var olmamış olabilir.</p>""" +
        """<p><a href="$PLAY_URL">Tezgah'ta benzer ilanlara göz atın</a></p>""",
)
