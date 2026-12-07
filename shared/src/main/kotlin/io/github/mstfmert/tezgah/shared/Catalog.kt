package io.github.mstfmert.tezgah.shared

import kotlinx.serialization.Serializable

// The category tree and the attributes each category asks for. The server serves this catalog
// (GET /api/v1/catalog) and clients cache it, so new categories or fields need no app update. A copy
// is bundled in the app for the very first launch and for offline use.

@Serializable
enum class AttributeType { TEXT, NUMBER, SELECT, BOOLEAN }

@Serializable
data class OptionDto(val value: String, val tr: String, val en: String)

@Serializable
data class AttributeDto(
    val key: String,
    val type: AttributeType,
    val labelTr: String,
    val labelEn: String,
    val options: List<OptionDto> = emptyList(),
    val unit: String? = null,
    val min: Long? = null,
    val max: Long? = null,
    val maxLength: Int = 40,
)

@Serializable
data class CategoryAttributeDto(val key: String, val required: Boolean = false, val filterable: Boolean = false)

@Serializable
data class CategoryDto(
    /** Stable id, e.g. `electronics.phones`. Never reused for a different category. */
    val id: String,
    val parentId: String? = null,
    val nameTr: String,
    val nameEn: String,
    /** Icon key the app maps to a vector icon. */
    val icon: String = "",
    val sortOrder: Int = 0,
    val attributes: List<CategoryAttributeDto> = emptyList(),
    /** Words that point to this category, used to suggest a category from a listing title. */
    val keywords: List<String> = emptyList(),
    /** Subject to extra legal rules (vehicles, real estate). */
    val regulated: Boolean = false,
    /** Listings need e-Devlet identity and ownership checks (EİDS) before they can be published. */
    val requiresVerification: Boolean = false,
    val isActive: Boolean = true,
)

@Serializable
data class CatalogDto(val version: String, val categories: List<CategoryDto>, val attributes: List<AttributeDto>) {
    private val byId by lazy { categories.associateBy { it.id } }
    private val attributeByKey by lazy { attributes.associateBy { it.key } }
    private val parentIds by lazy { categories.mapNotNull { it.parentId }.toSet() }

    fun category(id: String): CategoryDto? = byId[id]
    fun attribute(key: String): AttributeDto? = attributeByKey[key]
    fun isLeaf(id: String): Boolean = id in byId && id !in parentIds
    fun children(parentId: String?): List<CategoryDto> =
        categories.filter { it.parentId == parentId && it.isActive }.sortedBy { it.sortOrder }
    fun topLevel(): List<CategoryDto> = children(null)

    /** The category and all its descendants, for "browse a whole department" queries. */
    fun subtreeIds(id: String): Set<String> {
        val result = mutableSetOf(id)
        var frontier = listOf(id)
        while (frontier.isNotEmpty()) {
            frontier = categories.filter { it.parentId in frontier }.map { it.id }
            result += frontier
        }
        return result
    }

    /** Leaf categories a new listing can be placed in. */
    fun postableLeaves(): List<CategoryDto> =
        categories.filter { isLeaf(it.id) && it.isActive && !it.requiresVerification && (it.parentId?.let { p -> byId[p]?.isActive } ?: true) }
}

/** The bundled default catalog. Edit here, bump [VERSION], and every client picks it up. */
object DefaultCatalog {
    const val VERSION = "2026-12-07.2"

    private fun opt(value: String, tr: String, en: String = tr) = OptionDto(value, tr, en)
    private fun select(key: String, tr: String, en: String, vararg options: OptionDto) =
        AttributeDto(key, AttributeType.SELECT, tr, en, options.toList())
    private fun simple(vararg values: String) = values.map { OptionDto(it, it, it) }.toTypedArray()
    private val other = opt("other", "Diğer", "Other")

    private val colors = arrayOf(
        opt("black", "Siyah", "Black"), opt("white", "Beyaz", "White"), opt("gray", "Gri", "Gray"),
        opt("silver", "Gümüş", "Silver"), opt("gold", "Altın", "Gold"), opt("blue", "Mavi", "Blue"),
        opt("red", "Kırmızı", "Red"), opt("green", "Yeşil", "Green"), opt("pink", "Pembe", "Pink"),
        opt("purple", "Mor", "Purple"), opt("brown", "Kahverengi", "Brown"), opt("beige", "Bej", "Beige"), other,
    )

    val attributes: List<AttributeDto> = listOf(
        select("phone_brand", "Marka", "Brand",
            opt("apple", "Apple"), opt("samsung", "Samsung"), opt("xiaomi", "Xiaomi"), opt("huawei", "Huawei"),
            opt("oppo", "Oppo"), opt("realme", "Realme"), opt("google", "Google"), opt("honor", "Honor"), other),
        AttributeDto("model", AttributeType.TEXT, "Model", "Model", maxLength = 40),
        select("storage_gb", "Depolama", "Storage", *simple("32 GB", "64 GB", "128 GB", "256 GB", "512 GB", "1 TB")),
        select("color", "Renk", "Color", *colors),
        AttributeDto("warranty", AttributeType.BOOLEAN, "Garantisi devam ediyor", "Under warranty"),
        AttributeDto("imei_registered", AttributeType.BOOLEAN, "IMEI kaydı var", "IMEI registered"),
        select("computer_brand", "Marka", "Brand",
            opt("apple", "Apple"), opt("lenovo", "Lenovo"), opt("hp", "HP"), opt("dell", "Dell"), opt("asus", "Asus"),
            opt("acer", "Acer"), opt("msi", "MSI"), opt("monster", "Monster"), opt("casper", "Casper"), other),
        select("ram_gb", "RAM", "RAM", *simple("4 GB", "8 GB", "16 GB", "32 GB", "64 GB")),
        AttributeDto("screen_inch", AttributeType.NUMBER, "Ekran", "Screen", unit = "inç", min = 1, max = 120),
        select("console_platform", "Platform", "Platform",
            opt("playstation", "PlayStation"), opt("xbox", "Xbox"), opt("nintendo", "Nintendo"), opt("pc", "PC"), other),
        select("camera_type", "Tür", "Type",
            opt("mirrorless", "Aynasız", "Mirrorless"), opt("dslr", "DSLR"), opt("compact", "Kompakt", "Compact"),
            opt("action", "Aksiyon kamerası", "Action camera"), opt("lens", "Lens"), other),
        select("furniture_type", "Tür", "Type",
            opt("sofa", "Koltuk", "Sofa"), opt("bed", "Yatak / Baza", "Bed"), opt("wardrobe", "Dolap", "Wardrobe"),
            opt("table", "Masa", "Table"), opt("chair", "Sandalye", "Chair"), opt("shelf", "Raf / Kitaplık", "Shelf"),
            opt("tv_unit", "TV ünitesi", "TV unit"), other),
        select("material", "Malzeme", "Material",
            opt("wood", "Ahşap", "Wood"), opt("metal", "Metal"), opt("fabric", "Kumaş", "Fabric"),
            opt("leather", "Deri", "Leather"), opt("glass", "Cam", "Glass"), opt("plastic", "Plastik", "Plastic"), other),
        AttributeDto("dimensions", AttributeType.TEXT, "Ölçüler", "Dimensions", maxLength = 30),
        select("appliance_type", "Tür", "Type",
            opt("fridge", "Buzdolabı", "Fridge"), opt("washer", "Çamaşır makinesi", "Washing machine"),
            opt("dishwasher", "Bulaşık makinesi", "Dishwasher"), opt("oven", "Fırın", "Oven"),
            opt("dryer", "Kurutma makinesi", "Dryer"), opt("ac", "Klima", "Air conditioner"), other),
        select("appliance_brand", "Marka", "Brand",
            opt("arcelik", "Arçelik"), opt("beko", "Beko"), opt("bosch", "Bosch"), opt("siemens", "Siemens"),
            opt("vestel", "Vestel"), opt("samsung", "Samsung"), opt("lg", "LG"), opt("profilo", "Profilo"),
            opt("philips", "Philips"), opt("dyson", "Dyson"), opt("tefal", "Tefal"), other),
        select("energy_class", "Enerji sınıfı", "Energy class", *simple("A+++", "A++", "A+", "A", "B", "C", "D")),
        select("women_clothing_type", "Ürün", "Item",
            opt("dress", "Elbise", "Dress"), opt("top", "Bluz / Tişört", "Top"), opt("pants", "Pantolon", "Trousers"),
            opt("jeans", "Kot", "Jeans"), opt("skirt", "Etek", "Skirt"), opt("jacket", "Ceket / Mont", "Jacket / Coat"),
            opt("knit", "Triko / Kazak", "Knitwear"), other),
        select("men_clothing_type", "Ürün", "Item",
            opt("shirt", "Gömlek", "Shirt"), opt("tshirt", "Tişört", "T-shirt"), opt("pants", "Pantolon", "Trousers"),
            opt("jeans", "Kot", "Jeans"), opt("jacket", "Ceket / Mont", "Jacket / Coat"), opt("suit", "Takım elbise", "Suit"),
            opt("knit", "Triko / Kazak", "Knitwear"), other),
        select("clothing_size", "Beden", "Size", *simple("XS", "S", "M", "L", "XL", "XXL", "3XL")),
        select("shoe_size", "Numara", "Size", *simple("35", "36", "37", "38", "39", "40", "41", "42", "43", "44", "45", "46")),
        AttributeDto("fashion_brand", AttributeType.TEXT, "Marka", "Brand", maxLength = 30),
        select("bag_type", "Tür", "Type",
            opt("handbag", "El çantası", "Handbag"), opt("backpack", "Sırt çantası", "Backpack"),
            opt("crossbody", "Omuz çantası", "Crossbody"), opt("wallet", "Cüzdan", "Wallet"), other),
        select("kids_age", "Yaş grubu", "Age group",
            opt("0-6m", "0-6 ay", "0-6 months"), opt("6-12m", "6-12 ay", "6-12 months"), opt("1-2y", "1-2 yaş", "1-2 years"),
            opt("3-5y", "3-5 yaş", "3-5 years"), opt("6-9y", "6-9 yaş", "6-9 years"), opt("10y+", "10 yaş ve üzeri", "10+ years")),
        select("bike_type", "Tür", "Type",
            opt("mountain", "Dağ", "Mountain"), opt("road", "Yol", "Road"), opt("city", "Şehir", "City"),
            opt("kids", "Çocuk", "Kids"), opt("folding", "Katlanır", "Folding"), opt("scooter", "Scooter"), other),
        select("wheel_size", "Jant", "Wheel size", *simple("12\"", "16\"", "20\"", "24\"", "26\"", "27,5\"", "28\"", "29\"")),
        AttributeDto("electric", AttributeType.BOOLEAN, "Elektrikli", "Electric"),
        select("book_genre", "Tür", "Genre",
            opt("novel", "Roman", "Novel"), opt("non_fiction", "İnceleme / Araştırma", "Non-fiction"),
            opt("kids", "Çocuk", "Children's"), opt("textbook", "Ders / Sınav", "Textbook / Exam"),
            opt("comic", "Çizgi roman", "Comics"), opt("magazine", "Dergi", "Magazine"), other),
        select("language", "Dil", "Language", opt("tr", "Türkçe", "Turkish"), opt("en", "İngilizce", "English"), other),
        select("instrument_type", "Enstrüman", "Instrument",
            opt("guitar", "Gitar", "Guitar"), opt("piano", "Piyano / Klavye", "Piano / Keyboard"),
            opt("baglama", "Bağlama"), opt("violin", "Keman", "Violin"), opt("drums", "Davul / Bateri", "Drums"),
            opt("wind", "Üflemeli", "Wind"), other),
        select("power_source", "Güç", "Power",
            opt("corded", "Kablolu", "Corded"), opt("battery", "Akülü", "Battery"), opt("manual", "Manuel", "Manual")),
        AttributeDto("tool_brand", AttributeType.TEXT, "Marka", "Brand", maxLength = 30),
        select("pet_type", "Hayvan", "Pet",
            opt("cat", "Kedi", "Cat"), opt("dog", "Köpek", "Dog"), opt("bird", "Kuş", "Bird"),
            opt("fish", "Balık", "Fish"), other),
        AttributeDto("sealed", AttributeType.BOOLEAN, "Ambalajı açılmamış", "Unopened"),
        AttributeDto("tire_size", AttributeType.TEXT, "Ebat", "Size", maxLength = 20),
        AttributeDto("compatible_with", AttributeType.TEXT, "Uyumlu araç", "Fits", maxLength = 40),
    )

    private fun attrs(vararg keys: String): List<CategoryAttributeDto> = keys.map { raw ->
        val required = raw.endsWith("!")
        val key = raw.removeSuffix("!")
        CategoryAttributeDto(key, required = required, filterable = required)
    }

    private var order = 0
    private fun top(id: String, tr: String, en: String, icon: String) = CategoryDto(id, null, tr, en, icon, order++)
    private fun leaf(parent: String, id: String, tr: String, en: String, attributes: List<CategoryAttributeDto>, vararg keywords: String) =
        CategoryDto("$parent.$id", parent, tr, en, sortOrder = order++, attributes = attributes, keywords = keywords.toList())

    val categories: List<CategoryDto> = buildList {
        add(top("electronics", "Elektronik", "Electronics", "devices"))
        add(leaf("electronics", "phones", "Cep Telefonu", "Mobile phones", attrs("phone_brand!", "model!", "storage_gb!", "color", "imei_registered", "warranty"),
            "telefon", "iphone", "samsung", "galaxy", "xiaomi", "redmi", "cep", "huawei", "pixel"))
        add(leaf("electronics", "tablets", "Tablet", "Tablets", attrs("phone_brand", "model", "storage_gb", "warranty"), "tablet", "ipad", "tab"))
        add(leaf("electronics", "computers", "Bilgisayar", "Computers", attrs("computer_brand!", "model", "ram_gb", "storage_gb", "screen_inch", "warranty"),
            "laptop", "dizüstü", "bilgisayar", "notebook", "macbook", "masaüstü", "pc", "monitör", "ekran kartı", "işlemci"))
        add(leaf("electronics", "tv_audio", "TV ve Ses", "TV & audio", attrs("screen_inch", "warranty"),
            "televizyon", "tv", "hoparlör", "soundbar", "kulaklık", "airpods", "amfi", "projeksiyon"))
        add(leaf("electronics", "gaming", "Oyun ve Konsol", "Gaming", attrs("console_platform!", "warranty"),
            "playstation", "ps5", "ps4", "xbox", "nintendo", "switch", "konsol", "oyun", "joystick"))
        add(leaf("electronics", "cameras", "Fotoğraf ve Kamera", "Cameras", attrs("camera_type!", "warranty"),
            "fotoğraf makinesi", "kamera", "canon", "nikon", "sony", "lens", "gopro", "objektif"))
        add(leaf("electronics", "wearables", "Akıllı Saat ve Bileklik", "Wearables", attrs("model", "color"),
            "akıllı saat", "apple watch", "smartwatch", "bileklik"))
        add(leaf("electronics", "accessories", "Aksesuar", "Accessories", attrs(),
            "şarj", "kılıf", "powerbank", "kablo", "adaptör", "klavye", "mouse"))

        add(top("home", "Ev ve Yaşam", "Home & living", "chair"))
        add(leaf("home", "furniture", "Mobilya", "Furniture", attrs("furniture_type!", "material", "color", "dimensions"),
            "koltuk", "kanepe", "masa", "sandalye", "dolap", "yatak", "baza", "kitaplık", "sehpa", "gardırop", "berjer"))
        add(leaf("home", "decor", "Dekorasyon", "Decor", attrs("color"), "halı", "ayna", "tablo", "vazo", "perde", "dekor"))
        add(leaf("home", "kitchen", "Mutfak Gereçleri", "Kitchenware", attrs(), "tencere", "tava", "tabak", "bardak", "çatal", "kahve takımı", "çaydanlık"))
        add(leaf("home", "lighting", "Aydınlatma", "Lighting", attrs(), "masa lambası", "gece lambası", "lamba", "avize", "abajur", "aplik", "lambader"))
        add(leaf("home", "textiles", "Ev Tekstili", "Home textiles", attrs(), "nevresim", "yorgan", "battaniye", "havlu", "yastık"))

        add(top("appliances", "Beyaz Eşya ve Ev Aletleri", "Appliances", "kitchen"))
        add(leaf("appliances", "large", "Beyaz Eşya", "Large appliances", attrs("appliance_type!", "appliance_brand", "energy_class"),
            "buzdolabı", "çamaşır makinesi", "bulaşık makinesi", "fırın", "ocak", "kurutma", "derin dondurucu"))
        add(leaf("appliances", "small", "Küçük Ev Aletleri", "Small appliances", attrs("appliance_brand"),
            "süpürge", "blender", "kahve makinesi", "airfryer", "ütü", "tost makinesi", "robot süpürge", "dyson"))
        add(leaf("appliances", "climate", "Isıtma ve Soğutma", "Heating & cooling", attrs("appliance_brand", "energy_class"),
            "klima", "vantilatör", "ısıtıcı", "soba", "nem alma"))

        add(top("fashion", "Moda", "Fashion", "apparel"))
        add(leaf("fashion", "women", "Kadın Giyim", "Women's clothing", attrs("women_clothing_type!", "clothing_size!", "fashion_brand", "color"),
            "elbise", "bluz", "etek", "kadın", "tunik", "kaban", "trençkot"))
        add(leaf("fashion", "men", "Erkek Giyim", "Men's clothing", attrs("men_clothing_type!", "clothing_size!", "fashion_brand", "color"),
            "gömlek", "erkek", "takım elbise", "mont", "sweatshirt", "kazak"))
        add(leaf("fashion", "shoes", "Ayakkabı", "Shoes", attrs("shoe_size!", "fashion_brand", "color"),
            "ayakkabı", "sneaker", "bot", "çizme", "topuklu", "terlik", "nike", "adidas"))
        add(leaf("fashion", "bags", "Çanta ve Cüzdan", "Bags", attrs("bag_type!", "fashion_brand", "color"), "çanta", "cüzdan", "sırt çantası", "valiz"))
        add(leaf("fashion", "watches_jewelry", "Saat ve Takı", "Watches & jewelry", attrs("fashion_brand"),
            "saat", "kolye", "küpe", "bileklik", "yüzük", "takı"))

        add(top("kids", "Anne, Bebek ve Çocuk", "Baby & kids", "child"))
        add(leaf("kids", "strollers", "Bebek Arabası ve Oto Koltuğu", "Strollers & car seats", attrs("fashion_brand"),
            "bebek arabası", "puset", "oto koltuğu", "ana kucağı", "travel sistem"))
        add(leaf("kids", "clothing", "Çocuk Giyim", "Kids' clothing", attrs("kids_age!", "color"), "bebek kıyafeti", "çocuk mont", "zıbın", "tulum"))
        add(leaf("kids", "room", "Bebek ve Çocuk Odası", "Nursery", attrs(), "beşik", "park yatak", "mama sandalyesi", "çocuk odası"))
        add(leaf("kids", "toys", "Oyuncak", "Toys", attrs("kids_age"), "oyuncak", "lego", "puzzle", "bebek", "oyun halısı"))
        add(leaf("kids", "care", "Beslenme ve Bakım", "Feeding & care", attrs(), "biberon", "göğüs pompası", "mama", "emzik"))

        add(top("sports", "Spor ve Outdoor", "Sports & outdoors", "sports"))
        add(leaf("sports", "bikes", "Bisiklet ve Scooter", "Bikes & scooters", attrs("bike_type!", "wheel_size", "electric"),
            "bisiklet", "scooter", "jant", "kadro", "elektrikli scooter"))
        add(leaf("sports", "fitness", "Fitness", "Fitness", attrs(), "dambıl", "koşu bandı", "kondisyon bisikleti", "ağırlık", "yoga matı"))
        add(leaf("sports", "camping", "Kamp ve Outdoor", "Camping", attrs(), "çadır", "uyku tulumu", "kamp", "trekking"))
        add(leaf("sports", "team_racket", "Takım ve Raket Sporları", "Team & racket sports", attrs(), "top", "raket", "forma", "tenis", "basketbol"))
        add(leaf("sports", "winter_water", "Kış ve Su Sporları", "Winter & water sports", attrs(), "kayak", "snowboard", "sörf", "dalış", "paten"))

        add(top("hobby", "Hobi, Kitap ve Müzik", "Hobbies, books & music", "book"))
        add(leaf("hobby", "books", "Kitap ve Dergi", "Books & magazines", attrs("book_genre", "language"), "kitap", "roman", "dergi", "ansiklopedi", "test kitabı"))
        add(leaf("hobby", "instruments", "Müzik Aletleri", "Musical instruments", attrs("instrument_type!"),
            "gitar", "piyano", "keman", "bağlama", "saz", "davul", "org", "ukulele"))
        add(leaf("hobby", "media", "Plak, CD ve Film", "Records, CDs & films", attrs(), "plak", "cd", "dvd", "pikap"))
        add(leaf("hobby", "collectibles", "Koleksiyon ve Antika", "Collectibles & antiques", attrs(), "antika", "koleksiyon", "pul", "madeni para", "figür"))
        add(leaf("hobby", "crafts", "El Sanatları ve Hobi", "Crafts", attrs(), "boya", "tuval", "örgü", "dikiş makinesi", "maket"))

        add(top("diy", "Yapı Market ve Bahçe", "DIY & garden", "handyman"))
        add(leaf("diy", "tools", "El ve Elektrikli Aletler", "Tools", attrs("power_source", "tool_brand"),
            "matkap", "vidalama", "spiral", "testere", "alet çantası", "bosch", "makita"))
        add(leaf("diy", "garden", "Bahçe", "Garden", attrs(), "çim biçme", "bahçe", "hortum", "saksı", "mangal"))
        add(leaf("diy", "materials", "Yapı Malzemesi", "Building materials", attrs(), "fayans", "parke", "boya", "kapı", "pencere", "musluk"))

        add(top("pets", "Evcil Hayvan Ürünleri", "Pet supplies", "pets"))
        add(leaf("pets", "supplies", "Mama Kabı, Kafes ve Taşıma", "Supplies", attrs("pet_type!"), "kafes", "taşıma çantası", "kedi", "köpek", "tasma", "kum kabı"))
        add(leaf("pets", "aquarium", "Akvaryum", "Aquariums", attrs(), "akvaryum", "filtre"))

        add(top("beauty", "Kişisel Bakım ve Güzellik", "Beauty & personal care", "spa"))
        add(leaf("beauty", "devices", "Saç ve Cilt Bakım Aletleri", "Hair & skin devices", attrs("appliance_brand"),
            "saç kurutma", "düzleştirici", "epilatör", "tıraş makinesi", "maşa"))
        add(leaf("beauty", "fragrance", "Parfüm", "Fragrance", attrs("fashion_brand", "sealed"), "parfüm", "edp", "edt"))
        add(leaf("beauty", "cosmetics", "Kozmetik", "Cosmetics", attrs("sealed!"), "makyaj", "ruj", "fondöten", "krem", "kozmetik"))

        add(top("auto_parts", "Oto Aksesuar ve Yedek Parça", "Car parts & accessories", "car_repair"))
        add(leaf("auto_parts", "tires", "Lastik ve Jant", "Tires & wheels", attrs("tire_size!"), "lastik", "jant", "kış lastiği", "yaz lastiği"))
        add(leaf("auto_parts", "electronics", "Oto Ses ve Multimedya", "Car audio", attrs("compatible_with"), "teyp", "navigasyon", "araç kamerası", "oto hoparlör"))
        add(leaf("auto_parts", "accessories", "İç ve Dış Aksesuar", "Accessories", attrs("compatible_with"),
            "paspas", "koltuk kılıfı", "port bagaj", "far", "ayna", "yedek parça"))

        add(top("other", "Diğer", "Other", "category"))
        add(leaf("other", "misc", "Diğer Her Şey", "Everything else", attrs()))

        // Ready for EİDS (e-Devlet identity and ownership checks). Inactive until the integration is live.
        add(CategoryDto("vehicles", null, "Vasıta", "Vehicles", "directions_car", order++, regulated = true, requiresVerification = true, isActive = false))
        add(CategoryDto("vehicles.cars", "vehicles", "Otomobil", "Cars", sortOrder = order++, regulated = true, requiresVerification = true, isActive = false))
        add(CategoryDto("real_estate", null, "Emlak", "Real estate", "home_work", order++, regulated = true, requiresVerification = true, isActive = false))
        add(CategoryDto("real_estate.housing", "real_estate", "Konut", "Housing", sortOrder = order++, regulated = true, requiresVerification = true, isActive = false))
    }

    val catalog: CatalogDto = CatalogDto(VERSION, categories, attributes)
}
