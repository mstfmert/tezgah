package io.github.mstfmert.tezgah.server.routes

import io.github.mstfmert.tezgah.server.ApiException
import io.github.mstfmert.tezgah.server.AppConfig
import io.github.mstfmert.tezgah.server.media.MediaStorage
import io.github.mstfmert.tezgah.server.services.AccountService
import io.github.mstfmert.tezgah.server.services.ModerationService
import io.github.mstfmert.tezgah.server.services.TakedownForm
import io.github.mstfmert.tezgah.server.services.TakedownReason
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

fun Route.publicRoutes(config: AppConfig, catalog: CatalogDto, media: MediaStorage, accounts: AccountService, moderation: ModerationService) {
    get("/health") { call.respondText("ok") }

    // Hand-written, and checked against the real routes by a test, so it can't drift.
    get("/api/openapi.yaml") {
        val spec = PublicRoutesResources.openApi ?: return@get call.respond(HttpStatusCode.NotFound)
        call.respondText(spec, ContentType.parse("application/yaml"))
    }

    get("/legal/takedown") {
        call.respondText(takedownPage(emptyMap(), emptyList(), config), HTML)
    }

    rateLimit(AUTH_LIMIT) {
        post("/legal/takedown") {
            val form = call.receiveParameters()
            val values = listOf("name", "contact", "contentRef", "reason", "details", "declared").associateWith { form[it].orEmpty() }
            // Bots fill in every field, people never see this one: answer as if it worked and store nothing.
            if (form["website"].orEmpty().isNotEmpty()) return@post call.respondText(takedownReceived("TD-00000000"), HTML)
            try {
                val reference = moderation.submitTakedown(
                    TakedownForm(
                        values.getValue("name"),
                        values.getValue("contact"),
                        values.getValue("contentRef"),
                        values.getValue("reason"),
                        values.getValue("details"),
                        declared = values["declared"] == "yes",
                    ),
                )
                call.respondText(takedownReceived(reference), HTML)
            } catch (e: ApiException) {
                if (e.fields.isEmpty()) throw e
                val errors = e.fields.mapNotNull { TAKEDOWN_ERRORS[it.field] }
                call.respondText(takedownPage(values, errors, config), HTML, HttpStatusCode.UnprocessableEntity)
            }
        }
    }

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
        call.respondText(privacyNotice(config), HTML)
    }

    get("/account/delete") {
        call.respondText(deletionPage(null), HTML)
    }

    rateLimit(AUTH_LIMIT) {
        post("/account/delete") {
            val form = call.receiveParameters()
            val deleted = accounts.deleteWithCredentials(form["email"].orEmpty(), form["password"].orEmpty())
            val message = if (deleted) "Hesabınız ve ilanlarınız silindi." else "E-posta veya şifre hatalı."
            call.respondText(
                deletionPage(message),
                HTML,
                if (deleted) HttpStatusCode.OK else HttpStatusCode.Unauthorized,
            )
        }
    }
}

internal val HTML = ContentType.Text.Html.withParameter("charset", "utf-8")

private object PublicRoutesResources {
    val openApi: String? by lazy { PublicRoutesResources::class.java.getResource("/openapi/openapi.yaml")?.readText() }
}

internal fun page(title: String, body: String, head: String = "") = """
<!DOCTYPE html>
<html lang="tr"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escape(title)}</title>$head
<style>
body{font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;max-width:720px;margin:0 auto;padding:32px 20px;color:#1d1b20;line-height:1.6}
h1{font-size:1.6rem;margin-bottom:.2rem}h2{font-size:1.1rem;margin-top:1.8rem}.muted{color:#625b71}
form{display:grid;gap:12px;max-width:360px}input{font:inherit;padding:10px 12px;border:1px solid #cac4d0;border-radius:10px}
button{font:inherit;padding:12px;border:0;border-radius:12px;background:#b3261e;color:#fff;cursor:pointer}.note{padding:12px 16px;border-radius:12px;background:#f3edf7}
select,textarea{font:inherit;padding:10px 12px;border:1px solid #cac4d0;border-radius:10px;background:#fff}label{display:grid;gap:4px;font-weight:500}
form.wide{max-width:560px}.check{display:flex;gap:10px;align-items:flex-start;font-weight:400}.error{color:#b3261e}.hp{position:absolute;left:-9999px}
</style></head><body>$body</body></html>
""".trimIndent()

internal fun escape(value: String) = value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun deletionPage(message: String?) = page(
    "Tezgah hesabını sil",
    """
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
""",
)

private fun privacyNotice(config: AppConfig) = page(
    "Tezgah Aydınlatma Metni",
    """
<h1>Kişisel Verilerin Korunması Aydınlatma Metni</h1>
<p class="muted">Sürüm ${escape(config.privacyVersion)} · 6698 sayılı KVKK md. 10 kapsamında</p>

<h2>1. Hangi verileri işliyoruz?</h2>
<ul>
<li><b>Hesap:</b> e-posta adresi (şifreli saklanır), görünen ad, şifrenin geri döndürülemez özeti (bcrypt).</li>
<li><b>İlanlar:</b> başlık, açıklama, fiyat, kategori ve özellikleri, il/ilçe, fotoğraflar. Fotoğrafların konum ve cihaz bilgileri (EXIF) yüklenirken silinir.</li>
<li><b>Mesajlar:</b> alıcı ile satıcı arasındaki mesajlar. Veritabanında konuşmaya özel anahtarla şifreli (AES-256-GCM) saklanır.</li>
<li><b>Telefon (isteğe bağlı):</b> doğruladığınız cep telefonu numarası. Şifreli saklanır, hiçbir kullanıcıya gösterilmez; ilanınızda yalnızca "Telefon doğrulandı" rozeti görünür. SMS kodları yalnızca özet olarak tutulur ve 5 dakikada geçersiz olur.</li>
<li><b>Güvenlik:</b> oturum kayıtları (cihaz adı, son kullanım zamanı), engelleme ve şikâyet kayıtları, istek kayıtları.</li>
</ul>
<p>T.C. kimlik numarası, kesin konum ve rehber verisi <b>istemiyoruz</b>.</p>
<p>Bir mesaj şikâyet edildiğinde, yalnızca şikâyet edilen mesaj moderatörlerimiz tarafından okunabilir; konuşmanın geri kalanı şifreli kalır. Moderatörlerin her kararı kimin verdiğiyle birlikte kayıt altına alınır.</p>

<h2>2. Neden işliyoruz? (amaç ve hukuki sebep)</h2>
<ul>
<li>Hesabı açmak, ilan yayınlamak ve mesajlaşmayı sağlamak: sözleşmenin kurulması ve ifası (md. 5/2-c).</li>
<li>Dolandırıcılığı önlemek, şikâyetleri incelemek, hesap güvenliği: meşru menfaat (md. 5/2-f) ve hukuki yükümlülük (md. 5/2-ç).</li>
<li>Kampanya ve bülten bildirimleri: yalnızca ayrıca verdiğiniz açık rıza ile (md. 5/1). Rızayı istediğiniz zaman geri alabilirsiniz.</li>
<li>Kullanım istatistikleri ve çökme raporları (uygulamayı iyileştirmek için): yalnızca uygulamada ayrıca verdiğiniz açık rıza ile (md. 5/1). Rıza vermezseniz hiçbiri toplanmaz; <b>Profil &rsaquo; Gizlilik</b> ekranından istediğiniz zaman kapatabilirsiniz.</li>
</ul>

<h2>3. Kimlerle paylaşıyoruz?</h2>
<p>Verileriniz satılmaz ve reklam amacıyla paylaşılmaz. İlanınız ve görünen adınız herkese açıktır; e-posta adresiniz ve telefon numaranız hiçbir kullanıcıya gösterilmez. Yalnızca hizmeti sunmak için gereken altyapı sağlayıcılarıyla ve kanunen yetkili kurumların talebi üzerine paylaşılabilir:</p>
<ul>
<li><b>Barındırma ve depolama:</b> sunucularımız, veritabanımız ve ilan fotoğrafları.</li>
<li><b>SMS sağlayıcısı:</b> telefonunuzu doğrularken numaranız ve tek kullanımlık kod.</li>
<li><b>Bildirimler (Google Firebase Cloud Messaging):</b> yeni mesaj bildirimi için cihazınızın bildirim anahtarı, gönderenin görünen adı ve ilanın başlığı. Mesajın metni bildirime hiç konmaz.</li>
<li><b>Çökme raporları ve kullanım istatistikleri (Google Firebase Crashlytics ve Analytics), yalnızca rızanızla:</b> uygulama çöktüğünde telefon modeli, Android sürümü ve hatanın yeri; hangi ekranların açıldığı. Hesabınızla, mesajlarınızla ya da ilanlarınızla ilişkilendirilmez; reklam kimliği kullanılmaz. Google'ın sunucuları yurt dışında olabilir; bu aktarım da verdiğiniz açık rızaya dayanır.</li>
</ul>

<h2>4. Ne kadar saklıyoruz?</h2>
<ul>
<li>Hesap verileri hesabınız açık olduğu sürece; hesap silindiğinde hemen silinir.</li>
<li>Mesajlar, hesap silindikten sonra en fazla 180 gün (dolandırıcılık bildirimleri için), sonra metinleri silinir.</li>
<li>Oturum kayıtları en fazla 60 gün kullanılmazsa geçersiz olur.</li>
<li>Çökme raporları 90 gün, kullanım istatistikleri en fazla 2 ay saklanır.</li>
</ul>

<h2>5. Haklarınız (KVKK md. 11)</h2>
<p>Verilerinizin işlenip işlenmediğini öğrenme, bilgi ve kopyasını isteme, düzeltme, silme, itiraz ve zararın giderilmesini isteme haklarınız vardır. Uygulamada <b>Profil &rsaquo; Gizlilik</b> ekranından verilerinizin tamamını indirebilir ve hesabınızı silebilirsiniz. Diğer talepler için: <b>${escape(config.privacyContact)}</b></p>

<h2>6. İçerik şikâyeti</h2>
<p>Hakkınızı ihlal eden bir ilan için hesabınız olmasa da <a href="/legal/takedown">içerik kaldırma başvurusu</a> yapabilirsiniz (5651 sayılı Kanun).</p>
""",
)

private val TAKEDOWN_REASONS = linkedMapOf(
    TakedownReason.PERSONAL_RIGHTS to "Kişilik haklarımı ihlal ediyor",
    TakedownReason.PRIVACY to "Özel hayatımın gizliliğini ihlal ediyor",
    TakedownReason.COPYRIGHT to "Telif veya marka hakkımı ihlal ediyor",
    TakedownReason.ILLEGAL_ITEM to "Yasa dışı ürün veya hizmet",
    TakedownReason.FRAUD to "Dolandırıcılık",
    TakedownReason.OTHER to "Diğer",
)

private val TAKEDOWN_ERRORS = mapOf(
    "name" to "Adınızı ve soyadınızı yazın.",
    "contact" to "Size ulaşabileceğimiz bir e-posta adresi veya telefon numarası yazın.",
    "contentRef" to "İlanın bağlantısını veya numarasını yazın.",
    "reason" to "Bir gerekçe seçin.",
    "details" to "Açıklama en az 20, en fazla 4000 karakter olmalı.",
    "declared" to "Beyanı onaylamanız gerekiyor.",
)

private fun takedownPage(values: Map<String, String>, errors: List<String>, config: AppConfig) = page(
    "İçerik kaldırma başvurusu",
    """
<h1>İçerik kaldırma başvurusu</h1>
<p class="muted">5651 sayılı Kanun kapsamında. Hakkınızı ihlal ettiğini düşündüğünüz bir ilanı veya içeriği bize bildirin; başvuruları en geç 24 saat içinde inceleriz. Hesabınız olmasa da başvurabilirsiniz.</p>
${if (errors.isEmpty()) "" else "<div class=\"note error\"><ul>${errors.joinToString("") { "<li>${escape(it)}</li>" }}</ul></div>"}
<form method="post" action="/legal/takedown" class="wide">
<label>Ad soyad<input name="name" value="${escape(values["name"].orEmpty())}" maxlength="100" autocomplete="name" required></label>
<label>E-posta veya telefon<input name="contact" value="${escape(values["contact"].orEmpty())}" maxlength="200" autocomplete="email" required></label>
<label>İlan bağlantısı veya numarası<input name="contentRef" value="${escape(values["contentRef"].orEmpty())}" maxlength="500" required></label>
<label>Gerekçe<select name="reason" required><option value="">Seçin</option>${TAKEDOWN_REASONS.entries.joinToString("") { (reason, label) ->
        "<option value=\"${reason.name}\"${if (values["reason"] == reason.name) " selected" else ""}>${escape(label)}</option>"
    }}</select></label>
<label>Açıklama<textarea name="details" rows="6" minlength="20" maxlength="4000" required placeholder="İçerik hangi hakkınızı, nasıl ihlal ediyor?">${escape(values["details"].orEmpty())}</textarea></label>
<input name="website" class="hp" tabindex="-1" autocomplete="off" aria-hidden="true">
<label class="check"><input type="checkbox" name="declared" value="yes"${if (values["declared"] == "yes") " checked" else ""}> Bilgilerin doğru olduğunu, gerçeğe aykırı başvurunun hukuki sorumluluğunun bana ait olduğunu beyan ederim.</label>
<button type="submit">Başvuruyu gönder</button>
</form>
<p class="muted">Bilgileriniz yalnızca bu başvuruyu incelemek ve size dönmek için kullanılır, şifreli saklanır. Mahkeme ve resmî kurum yazıları için: ${escape(config.privacyContact)}</p>
""",
)

private fun takedownReceived(reference: String) = page(
    "Başvurunuz alındı",
    """
<h1>Başvurunuz alındı</h1>
<p class="note">Başvuru numaranız: <b>${escape(reference)}</b></p>
<p>En geç 24 saat içinde inceleyip verdiğiniz iletişim bilgisinden size döneceğiz. Takip için başvuru numaranızı saklayın.</p>
""",
)
