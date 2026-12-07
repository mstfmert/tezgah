package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.AppConfig
import io.github.mstfmert.tezgah.server.media.MediaStorage
import io.github.mstfmert.tezgah.server.services.AccountService
import io.github.mstfmert.tezgah.shared.AppConfigDto
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.ktor.http.CacheControl
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.plugins.ratelimit.rateLimit
import io.ktor.server.request.receiveParameters
import io.ktor.server.response.cacheControl
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post

fun Route.publicRoutes(config: AppConfig, catalog: CatalogDto, media: MediaStorage, accounts: AccountService) {
    get("/health") { call.respondText("ok") }

    get("$API/config") {
        call.respond(AppConfigDto(minVersionCode = config.minVersionCode, catalogVersion = catalog.version))
    }

    // The catalog changes rarely: clients revalidate with its version as the ETag and usually get 304.
    get("$API/catalog") {
        val etag = "\"${catalog.version}\""
        call.response.header(HttpHeaders.ETag, etag)
        call.response.cacheControl(CacheControl.MaxAge(maxAgeSeconds = 3600))
        if (call.request.headers[HttpHeaders.IfNoneMatch] == etag) {
            call.respond(HttpStatusCode.NotModified)
        } else {
            call.respond(catalog)
        }
    }

    // Photo keys are random and never reused, so files can be cached forever (by phones and a CDN).
    get("/media/{path...}") {
        val key = call.parameters.getAll("path").orEmpty().joinToString("/")
        val file = media.localFile(key) ?: return@get call.respond(HttpStatusCode.NotFound)
        call.response.cacheControl(CacheControl.MaxAge(maxAgeSeconds = 31_536_000, visibility = CacheControl.Visibility.Public))
        call.response.header("X-Content-Type-Options", "nosniff")
        call.respondFile(file.toFile())
    }

    get("/legal/privacy") {
        call.respondText(privacyNotice(config), ContentType.Text.Html.withParameter("charset", "utf-8"))
    }

    get("/account/delete") {
        call.respondText(deletionPage(null), ContentType.Text.Html.withParameter("charset", "utf-8"))
    }

    rateLimit(AUTH_LIMIT) {
        post("/account/delete") {
            val form = call.receiveParameters()
            val deleted = accounts.deleteWithCredentials(form["email"].orEmpty(), form["password"].orEmpty())
            val message = if (deleted) "Hesabınız ve ilanlarınız silindi." else "E-posta veya şifre hatalı."
            call.respondText(deletionPage(message), ContentType.Text.Html.withParameter("charset", "utf-8"),
                if (deleted) HttpStatusCode.OK else HttpStatusCode.Unauthorized)
        }
    }
}

private fun page(title: String, body: String) = """
<!DOCTYPE html>
<html lang="tr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escape(title)}</title>
<style>
body{font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;max-width:720px;margin:0 auto;padding:32px 20px;color:#1d1b20;line-height:1.6}
h1{font-size:1.6rem;margin-bottom:.2rem}h2{font-size:1.1rem;margin-top:1.8rem}.muted{color:#625b71}
form{display:grid;gap:12px;max-width:360px}input{font:inherit;padding:10px 12px;border:1px solid #cac4d0;border-radius:10px}
button{font:inherit;padding:12px;border:0;border-radius:12px;background:#b3261e;color:#fff;cursor:pointer}.note{padding:12px 16px;border-radius:12px;background:#f3edf7}
</style></head><body>$body</body></html>
""".trimIndent()

private fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun deletionPage(message: String?) = page("Tezgah hesabını sil", """
<h1>Tezgah hesabını sil</h1>
<p class="muted">Uygulamaya erişiminiz yoksa hesabınızı buradan silebilirsiniz. Uygulamada: Profil &rsaquo; Ayarlar &rsaquo; Hesabı sil.</p>
${message?.let { "<p class=\"note\">${escape(it)}</p>" }.orEmpty()}
<h2>Neler silinir?</h2>
<ul>
<li>Hesap bilgileriniz (e-posta, ad, şifre), oturumlarınız ve favorileriniz hemen silinir.</li>
<li>İlanlarınız yayından kalkar, fotoğrafları silinir.</li>
<li>Yazdığınız mesajlar, karşı tarafın olası dolandırıcılık bildirimleri için en fazla 180 gün şifreli olarak saklanır, sonra metinleri silinir.</li>
</ul>
<form method="post" action="/account/delete">
<input type="email" name="email" placeholder="E-posta" autocomplete="username" required>
<input type="password" name="password" placeholder="Şifre" autocomplete="current-password" required>
<button type="submit">Hesabımı kalıcı olarak sil</button>
</form>
""")

private fun privacyNotice(config: AppConfig) = page("Tezgah Aydınlatma Metni", """
<h1>Kişisel Verilerin Korunması Aydınlatma Metni</h1>
<p class="muted">Sürüm ${escape(config.privacyVersion)} · 6698 sayılı KVKK md. 10 kapsamında</p>

<h2>1. Hangi verileri işliyoruz?</h2>
<ul>
<li><b>Hesap:</b> e-posta adresi (şifreli saklanır), görünen ad, şifrenin geri döndürülemez özeti (bcrypt).</li>
<li><b>İlanlar:</b> başlık, açıklama, fiyat, kategori ve özellikleri, il/ilçe, fotoğraflar. Fotoğrafların konum ve cihaz bilgileri (EXIF) yüklenirken silinir.</li>
<li><b>Mesajlar:</b> alıcı ile satıcı arasındaki mesajlar. Veritabanında konuşmaya özel anahtarla şifreli (AES-256-GCM) saklanır.</li>
<li><b>Güvenlik:</b> oturum kayıtları (cihaz adı, son kullanım zamanı), engelleme ve şikâyet kayıtları, istek kayıtları.</li>
</ul>
<p>Telefon numarası, T.C. kimlik numarası, kesin konum ve rehber verisi <b>istemiyoruz</b>.</p>

<h2>2. Neden işliyoruz? (amaç ve hukuki sebep)</h2>
<ul>
<li>Hesabı açmak, ilan yayınlamak ve mesajlaşmayı sağlamak: sözleşmenin kurulması ve ifası (md. 5/2-c).</li>
<li>Dolandırıcılığı önlemek, şikâyetleri incelemek, hesap güvenliği: meşru menfaat (md. 5/2-f) ve hukuki yükümlülük (md. 5/2-ç).</li>
<li>Kampanya ve bülten bildirimleri: yalnızca ayrıca verdiğiniz açık rıza ile (md. 5/1). Rızayı istediğiniz zaman geri alabilirsiniz.</li>
</ul>

<h2>3. Kimlerle paylaşıyoruz?</h2>
<p>Verileriniz satılmaz ve reklam amacıyla paylaşılmaz. Yalnızca altyapı hizmeti aldığımız barındırma sağlayıcısı ile ve kanunen yetkili kurumların talebi üzerine paylaşılabilir. İlanınız ve görünen adınız herkese açıktır; e-posta adresiniz hiçbir kullanıcıya gösterilmez.</p>

<h2>4. Ne kadar saklıyoruz?</h2>
<ul>
<li>Hesap verileri hesabınız açık olduğu sürece; hesap silindiğinde hemen silinir.</li>
<li>Mesajlar, hesap silindikten sonra en fazla 180 gün (dolandırıcılık bildirimleri için), sonra metinleri silinir.</li>
<li>Oturum kayıtları en fazla 60 gün kullanılmazsa geçersiz olur.</li>
</ul>

<h2>5. Haklarınız (KVKK md. 11)</h2>
<p>Verilerinizin işlenip işlenmediğini öğrenme, bilgi ve kopyasını isteme, düzeltme, silme, itiraz ve zararın giderilmesini isteme haklarınız vardır. Uygulamada <b>Profil &rsaquo; Gizlilik</b> ekranından verilerinizin tamamını indirebilir ve hesabınızı silebilirsiniz. Diğer talepler için: <b>${escape(config.privacyContact)}</b></p>
""")
