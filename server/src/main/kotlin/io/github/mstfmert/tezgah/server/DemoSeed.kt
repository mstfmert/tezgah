package io.github.mstfmert.tezgah.server

import io.github.mstfmert.tezgah.server.auth.PasswordHasher
import io.github.mstfmert.tezgah.server.db.ChatRepository
import io.github.mstfmert.tezgah.server.db.ListingRepository
import io.github.mstfmert.tezgah.server.db.UserRepository
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.Category.BOOKS
import io.github.mstfmert.tezgah.shared.Category.ELECTRONICS
import io.github.mstfmert.tezgah.shared.Category.FASHION
import io.github.mstfmert.tezgah.shared.Category.HOBBY
import io.github.mstfmert.tezgah.shared.Category.HOME
import io.github.mstfmert.tezgah.shared.Category.KIDS
import io.github.mstfmert.tezgah.shared.Category.VEHICLES
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.ItemCondition
import org.slf4j.LoggerFactory
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Fills an empty database with sample users, listings and a conversation for local development. */
class DemoSeed(
    private val users: UserRepository,
    private val listings: ListingRepository,
    private val chats: ChatRepository,
    private val images: ImageStore,
) {
    private val log = LoggerFactory.getLogger(DemoSeed::class.java)

    private data class Item(val title: String, val description: String, val tl: Long, val category: Category, val condition: ItemCondition, val city: String)

    private val items = listOf(
        Item("iPhone 13 128 GB, kutulu", "Pil sağlığı %88. Ekranında çizik yok, kılıfla kullanıldı. Faturası ve kutusu duruyor.", 21_500, ELECTRONICS, ItemCondition.GOOD, "İstanbul"),
        Item("Ahşap yemek masası ve 4 sandalye", "Masif meşe, 160x90 cm. Taşınma nedeniyle satılık, sandalyelerin minderleri yeni.", 9_750, HOME, ItemCondition.GOOD, "Ankara"),
        Item("Dağ bisikleti 27,5 jant", "21 vites, hidrolik disk fren. Yeni bakım yapıldı, lastikler yeni.", 7_200, HOBBY, ItemCondition.LIKE_NEW, "İzmir"),
        Item("Bebek arabası, travel sistem", "Ana kucağı ve oto koltuğu dahil. Tek çocukta kullanıldı, temiz.", 4_300, KIDS, ItemCondition.GOOD, "Bursa"),
        Item("Kış montu, erkek L beden", "Kaz tüyü dolgulu, su itici. Bir sezon giyildi.", 1_850, FASHION, ItemCondition.LIKE_NEW, "İstanbul"),
        Item("PlayStation 5 + 2 kol", "Disk sürümlü. Garantisi devam ediyor, 3 oyun hediye.", 24_900, ELECTRONICS, ItemCondition.LIKE_NEW, "Antalya"),
        Item("Klasik roman seti, 20 kitap", "Dünya klasikleri, iyi durumda. Toplu satılır.", 650, BOOKS, ItemCondition.GOOD, "Eskişehir"),
        Item("Çamaşır makinesi 9 kg", "A+++ enerji sınıfı, 3 yıllık. Sorunsuz çalışıyor.", 8_400, HOME, ItemCondition.GOOD, "Ankara"),
        Item("Elektrikli scooter", "Menzil 30 km, katlanabilir. Şarj aleti ile birlikte.", 6_100, VEHICLES, ItemCondition.GOOD, "İstanbul"),
        Item("Akustik gitar ve çanta", "Yeni başlayanlar için ideal, teller yeni değişti.", 2_250, HOBBY, ItemCondition.GOOD, "Konya"),
        Item("Laptop 15,6\" i7 16 GB RAM", "SSD 512 GB, ekran kartı RTX 3050. Oyun ve iş için.", 27_800, ELECTRONICS, ItemCondition.GOOD, "İzmir"),
        Item("Çocuk karyolası, ahşap", "Yatağıyla birlikte, kenarları ayarlanabilir.", 2_900, KIDS, ItemCondition.FAIR, "Kocaeli"),
        Item("Deri ceket, kadın M", "Hakiki deri, az giyildi. Kuru temizlemeden yeni geldi.", 3_400, FASHION, ItemCondition.LIKE_NEW, "Ankara"),
        Item("Köşe koltuk takımı", "Gri kumaş, yıkanabilir kılıf. Evden alınacak.", 15_500, HOME, ItemCondition.GOOD, "İstanbul"),
        Item("Kamp çadırı 4 kişilik", "Su geçirmez, iki kez kullanıldı. Kurulumu kolay.", 2_100, HOBBY, ItemCondition.LIKE_NEW, "Muğla"),
        Item("YKS hazırlık kitapları", "2025 basım, içleri temiz. Matematik ve fen seti.", 900, BOOKS, ItemCondition.GOOD, "Bursa"),
        Item("Akıllı saat, GPS'li", "Nabız ve uyku takibi, kordonu yeni. Kutusu var.", 3_750, ELECTRONICS, ItemCondition.LIKE_NEW, "İstanbul"),
        Item("Motosiklet kaskı, M beden", "Çift vizörlü, kazası yok.", 1_600, VEHICLES, ItemCondition.GOOD, "Adana"),
        Item("Kahve makinesi, espresso", "Süt köpürtücülü, kireci düzenli temizlendi.", 4_950, HOME, ItemCondition.GOOD, "İzmir"),
        Item("LEGO şehir seti", "Tüm parçaları tam, kitapçığıyla.", 1_200, KIDS, ItemCondition.LIKE_NEW, "Ankara"),
        Item("Spor ayakkabı 42 numara", "Koşu ayakkabısı, birkaç kez giyildi.", 1_450, FASHION, ItemCondition.LIKE_NEW, "Antalya"),
        Item("Ütü masası ve buharlı ütü", "Birlikte satılır, sorunsuz.", 1_100, HOME, ItemCondition.FAIR, "Kayseri"),
    )

    suspend fun seedIfEmpty() {
        if (users.count() > 0) return
        val hash = PasswordHasher.hash("demo1234")
        val now = System.currentTimeMillis()
        val ayse = users.create("ayse@demo.tezgah", hash, "Ayşe K.", now)!!
        val mehmet = users.create("mehmet@demo.tezgah", hash, "Mehmet D.", now)!!
        val zeynep = users.create("zeynep@demo.tezgah", hash, "Zeynep A.", now)!!
        val sellers = listOf(ayse, mehmet, zeynep)

        items.forEachIndexed { index, item ->
            val seller = sellers[index % sellers.size]
            val listing = listings.create(
                seller.id,
                CreateListingRequest(item.title, item.description, item.tl * 100, item.category, item.condition, item.city),
                now = now - index * 47 * 60_000L,
            )
            listings.addPhoto(listing.id, images.save(placeholder(item.title, item.category)), seller.id)
        }

        val first = listings.bySeller(ayse.id).first()
        val conversation = chats.start(first.id, buyerId = mehmet.id, now = now)
        chats.send(conversation.id, mehmet.id, "Merhaba, ilan hâlâ güncel mi?", now - 600_000)
        chats.send(conversation.id, ayse.id, "Merhaba, evet güncel.", now - 540_000)
        chats.send(conversation.id, mehmet.id, "Yarın akşam bakmaya gelebilir miyim?", now - 480_000)
        listings.setFavorite(mehmet.id, first.id, favorite = true)
        log.info("Seeded demo data: 3 users (password demo1234), ${items.size} listings")
    }

    private val palette = mapOf(
        ELECTRONICS to (Color(0x2E5BFF) to Color(0x8EA8FF)),
        HOME to (Color(0xC0603A) to Color(0xF2B48C)),
        FASHION to (Color(0xB0306A) to Color(0xF29CC2)),
        VEHICLES to (Color(0x37474F) to Color(0x90A4AE)),
        HOBBY to (Color(0x2E7D32) to Color(0x9CCC65)),
        BOOKS to (Color(0x6D4C41) to Color(0xD7B899)),
        KIDS to (Color(0xF57F17) to Color(0xFFE082)),
        Category.OTHER to (Color(0x455A64) to Color(0xB0BEC5)),
    )

    /** Draws a simple branded placeholder photo so the demo feed isn't empty grey boxes. */
    private fun placeholder(title: String, category: Category): ByteArray {
        val w = 900
        val h = 900
        val image = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        val (dark, light) = palette.getValue(category)
        g.paint = GradientPaint(0f, 0f, light, w.toFloat(), h.toFloat(), dark)
        g.fillRect(0, 0, w, h)
        g.color = Color(255, 255, 255, 40)
        g.stroke = BasicStroke(28f)
        g.drawOval(w - 420, -160, 560, 560)
        g.drawOval(-200, h - 260, 420, 420)
        g.color = Color.WHITE
        g.font = Font(Font.SANS_SERIF, Font.BOLD, 72)
        val words = title.split(' ')
        val lines = mutableListOf<String>()
        var line = ""
        for (word in words) {
            val candidate = if (line.isEmpty()) word else "$line $word"
            if (g.fontMetrics.stringWidth(candidate) > w - 160) { lines += line; line = word } else line = candidate
        }
        if (line.isNotEmpty()) lines += line
        val startY = h / 2 - (lines.size * 86) / 2 + 62
        lines.take(5).forEachIndexed { i, text -> g.drawString(text, 80, startY + i * 86) }
        g.dispose()
        return ByteArrayOutputStream().use { out ->
            ImageIO.write(image, "jpg", out)
            out.toByteArray()
        }
    }
}
