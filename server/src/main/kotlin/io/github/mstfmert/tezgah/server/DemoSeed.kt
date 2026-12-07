package io.github.mstfmert.tezgah.server

import io.github.mstfmert.tezgah.server.auth.Passwords
import io.github.mstfmert.tezgah.server.media.ImagePipeline
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ItemCondition.FAIR
import io.github.mstfmert.tezgah.shared.ItemCondition.GOOD
import io.github.mstfmert.tezgah.shared.ItemCondition.LIKE_NEW
import io.github.mstfmert.tezgah.shared.MessageSafety
import io.github.mstfmert.tezgah.shared.Rules
import org.slf4j.LoggerFactory
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.UUID
import javax.imageio.ImageIO

/** Fills an empty database with sample users, listings and a conversation for local development. */
class DemoSeed(private val s: Services) {
    private val log = LoggerFactory.getLogger(DemoSeed::class.java)

    private class Item(
        val title: String,
        val description: String,
        val tl: Long,
        val categoryId: String,
        val condition: ItemCondition,
        val city: String,
        val district: String,
        val attributes: Map<String, String> = emptyMap(),
    )

    private val items = listOf(
        Item("iPhone 13 128 GB, kutulu", "Pil sağlığı %88. Ekranında çizik yok, kılıfla kullanıldı. Faturası ve kutusu duruyor.", 21_500, "electronics.phones", GOOD, "İstanbul", "Kadıköy",
            mapOf("phone_brand" to "apple", "model" to "iPhone 13", "storage_gb" to "128 GB", "color" to "blue", "imei_registered" to "true")),
        Item("Ahşap yemek masası ve 4 sandalye", "Masif meşe, 160x90 cm. Taşınma nedeniyle satılık, sandalyelerin minderleri yeni.", 9_750, "home.furniture", GOOD, "Ankara", "Çankaya",
            mapOf("furniture_type" to "table", "material" to "wood", "dimensions" to "160x90 cm")),
        Item("Dağ bisikleti 27,5 jant", "21 vites, hidrolik disk fren. Yeni bakım yapıldı, lastikler yeni.", 7_200, "sports.bikes", LIKE_NEW, "İzmir", "Karşıyaka",
            mapOf("bike_type" to "mountain", "wheel_size" to "27,5\"")),
        Item("Bebek arabası, travel sistem", "Ana kucağı ve oto koltuğu dahil. Tek çocukta kullanıldı, temiz.", 4_300, "kids.strollers", GOOD, "Bursa", "Nilüfer"),
        Item("Kış montu, erkek L beden", "Kaz tüyü dolgulu, su itici. Bir sezon giyildi.", 1_850, "fashion.men", LIKE_NEW, "İstanbul", "Beşiktaş",
            mapOf("men_clothing_type" to "jacket", "clothing_size" to "L", "color" to "black")),
        Item("PlayStation 5 + 2 kol", "Disk sürümlü. Garantisi devam ediyor, 3 oyun hediye.", 24_900, "electronics.gaming", LIKE_NEW, "Antalya", "Muratpaşa",
            mapOf("console_platform" to "playstation", "warranty" to "true")),
        Item("Klasik roman seti, 20 kitap", "Dünya klasikleri, iyi durumda. Toplu satılır.", 650, "hobby.books", GOOD, "Eskişehir", "Tepebaşı",
            mapOf("book_genre" to "novel", "language" to "tr")),
        Item("Çamaşır makinesi 9 kg", "A+++ enerji sınıfı, 3 yıllık. Sorunsuz çalışıyor.", 8_400, "appliances.large", GOOD, "Ankara", "Yenimahalle",
            mapOf("appliance_type" to "washer", "appliance_brand" to "arcelik", "energy_class" to "A+++")),
        Item("Elektrikli scooter", "Menzil 30 km, katlanabilir. Şarj aleti ile birlikte.", 6_100, "sports.bikes", GOOD, "İstanbul", "Ataşehir",
            mapOf("bike_type" to "scooter", "electric" to "true")),
        Item("Akustik gitar ve çanta", "Yeni başlayanlar için ideal, teller yeni değişti.", 2_250, "hobby.instruments", GOOD, "Konya", "Selçuklu",
            mapOf("instrument_type" to "guitar")),
        Item("Laptop 15,6\" i7 16 GB RAM", "SSD 512 GB, ekran kartı RTX 3050. Oyun ve iş için.", 27_800, "electronics.computers", GOOD, "İzmir", "Bornova",
            mapOf("computer_brand" to "lenovo", "ram_gb" to "16 GB", "storage_gb" to "512 GB", "screen_inch" to "16")),
        Item("Çocuk karyolası, ahşap", "Yatağıyla birlikte, kenarları ayarlanabilir.", 2_900, "kids.room", FAIR, "Kocaeli", "İzmit"),
        Item("Deri ceket, kadın M", "Hakiki deri, az giyildi. Kuru temizlemeden yeni geldi.", 3_400, "fashion.women", LIKE_NEW, "Ankara", "Çankaya",
            mapOf("women_clothing_type" to "jacket", "clothing_size" to "M", "color" to "brown")),
        Item("Köşe koltuk takımı", "Gri kumaş, yıkanabilir kılıf. Evden alınacak.", 15_500, "home.furniture", GOOD, "İstanbul", "Üsküdar",
            mapOf("furniture_type" to "sofa", "material" to "fabric", "color" to "gray")),
        Item("Kamp çadırı 4 kişilik", "Su geçirmez, iki kez kullanıldı. Kurulumu kolay.", 2_100, "sports.camping", LIKE_NEW, "Muğla", "Bodrum"),
        Item("YKS hazırlık kitapları", "2025 basım, içleri temiz. Matematik ve fen seti.", 900, "hobby.books", GOOD, "Bursa", "Osmangazi",
            mapOf("book_genre" to "textbook", "language" to "tr")),
        Item("Akıllı saat, GPS'li", "Nabız ve uyku takibi, kordonu yeni. Kutusu var.", 3_750, "electronics.wearables", LIKE_NEW, "İstanbul", "Şişli",
            mapOf("model" to "Galaxy Watch 5", "color" to "black")),
        Item("Kış lastiği 205/55 R16, 4 adet", "İki sezon kullanıldı, diş derinliği iyi. Jantsız.", 6_000, "auto_parts.tires", GOOD, "Adana", "Seyhan",
            mapOf("tire_size" to "205/55 R16")),
        Item("Kahve makinesi, espresso", "Süt köpürtücülü, kireci düzenli temizlendi.", 4_950, "appliances.small", GOOD, "İzmir", "Konak",
            mapOf("appliance_brand" to "philips")),
        Item("LEGO şehir seti", "Tüm parçaları tam, kitapçığıyla.", 1_200, "kids.toys", LIKE_NEW, "Ankara", "Etimesgut",
            mapOf("kids_age" to "6-9y")),
        Item("Spor ayakkabı 42 numara", "Koşu ayakkabısı, birkaç kez giyildi.", 1_450, "fashion.shoes", LIKE_NEW, "Antalya", "Konyaaltı",
            mapOf("shoe_size" to "42", "fashion_brand" to "Nike", "color" to "white")),
        Item("Akülü vidalama seti", "18V, iki bataryalı. Çantası ve uç seti var.", 2_350, "diy.tools", GOOD, "Kayseri", "Melikgazi",
            mapOf("power_source" to "battery", "tool_brand" to "Bosch")),
    )

    suspend fun seedIfEmpty() {
        if (s.db.read { s.users.count(this) } > 0) return
        val hash = Passwords.hash("demo1234")
        val now = s.config.clock.millis()
        val ids = s.db.tx {
            listOf("ayse" to "Ayşe K.", "mehmet" to "Mehmet D.", "zeynep" to "Zeynep A.").map { (handle, name) ->
                // Demo accounts are a few days old, so they are past the new-account limits.
                s.users.create(this, "$handle@demo.tezgah", hash, name, false, s.config.privacyVersion, now - 7 * 86_400_000L)!!
            }
        }
        val (ayse, mehmet) = ids

        val created = items.mapIndexed { index, item ->
            val request = CreateListingRequest(item.title, item.description, item.tl * 100, item.categoryId, item.condition, item.city,
                item.district, negotiable = index % 3 != 0, attributes = item.attributes)
            val errors = Rules.validate(request, s.catalog)
            check(errors.isEmpty()) { "Demo listing '${item.title}' is invalid: $errors" }
            val seller = ids[index % ids.size]
            val id = s.db.tx { s.listings.create(this, seller, request, now - index * 47 * 60_000L) }
            addPhoto(id, placeholder(item.title, item.categoryId.substringBefore('.')))
            id
        }

        val first = created.first()
        s.db.tx {
            val (conversation, _) = s.chats.create(this, first, mehmet, ayse, now - 700_000)
            listOf(
                mehmet to "Merhaba, ilan hâlâ güncel mi?",
                ayse to "Merhaba, evet güncel.",
                mehmet to "Yarın akşam Kadıköy'de bakmaya gelebilir miyim?",
            ).forEachIndexed { i, (sender, text) ->
                s.chats.appendText(this, conversation, sender, text, MessageSafety.analyze(text), "seed-$i", now - 600_000 + i * 60_000L)
            }
            s.listings.setFavorite(this, mehmet, first, true, now)
        }
        log.info("Seeded demo data: 3 users (password demo1234), ${items.size} listings")
    }

    private suspend fun addPhoto(listingId: UUID, bytes: ByteArray) {
        val processed = ImagePipeline.process(bytes)
        val photoId = Ids.new()
        val shard = photoId.toString().takeLast(2)
        val large = "p/$shard/${photoId}_l.jpg"
        val thumb = "p/$shard/${photoId}_t.jpg"
        s.media.put(large, processed.large, "image/jpeg")
        s.media.put(thumb, processed.thumb, "image/jpeg")
        s.db.tx { s.listings.addPhoto(this, listingId, photoId, large, thumb, processed.width, processed.height, processed.thumbHash, s.config.clock.millis()) }
    }

    private val palette = mapOf(
        "electronics" to (Color(0x2E5BFF) to Color(0x8EA8FF)),
        "home" to (Color(0xC0603A) to Color(0xF2B48C)),
        "appliances" to (Color(0x00796B) to Color(0x80CBC4)),
        "fashion" to (Color(0xB0306A) to Color(0xF29CC2)),
        "kids" to (Color(0xF57F17) to Color(0xFFE082)),
        "sports" to (Color(0x2E7D32) to Color(0x9CCC65)),
        "hobby" to (Color(0x6D4C41) to Color(0xD7B899)),
        "diy" to (Color(0x5D4037) to Color(0xFFB74D)),
        "auto_parts" to (Color(0x37474F) to Color(0x90A4AE)),
    )

    /** Draws a simple branded placeholder photo so the demo feed isn't grey boxes. */
    private fun placeholder(title: String, department: String): ByteArray {
        val w = 1200
        val h = 1200
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        val (dark, light) = palette[department] ?: (Color(0x455A64) to Color(0xB0BEC5))
        g.paint = GradientPaint(0f, 0f, light, w.toFloat(), h.toFloat(), dark)
        g.fillRect(0, 0, w, h)
        g.color = Color(255, 255, 255, 40)
        g.stroke = BasicStroke(36f)
        g.drawOval(w - 560, -210, 750, 750)
        g.drawOval(-260, h - 350, 560, 560)
        g.color = Color.WHITE
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 96)
        val lines = mutableListOf<String>()
        var line = ""
        for (word in title.split(' ')) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (g.fontMetrics.stringWidth(candidate) > w - 210) { lines += line; line = word } else line = candidate
        }
        if (line.isNotEmpty()) lines += line
        val startY = h / 2 - (lines.size * 115) / 2 + 82
        lines.take(5).forEachIndexed { i, text -> g.drawString(text, 105, startY + i * 115) }
        g.dispose()
        return ByteArrayOutputStream().use { out ->
            ImageIO.write(image, "jpg", out)
            out.toByteArray()
        }
    }
}
