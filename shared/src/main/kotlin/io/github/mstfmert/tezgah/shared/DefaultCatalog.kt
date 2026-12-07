package io.github.mstfmert.tezgah.shared

import io.github.mstfmert.tezgah.shared.AttributeGroup.CONDITION
import io.github.mstfmert.tezgah.shared.AttributeGroup.GENERAL
import io.github.mstfmert.tezgah.shared.AttributeGroup.SPECS

/** The bundled default catalog. Edit here, bump [VERSION], and every client picks it up. */
object DefaultCatalog {
    const val VERSION = "2026-12-08.1"

    // ---- Builders ----

    private fun opt(value: String, tr: String, en: String = tr) = OptionDto(value, tr, en)
    private fun simple(vararg values: String) = values.map { OptionDto(it, it, it) }

    private fun select(key: String, tr: String, en: String, options: List<OptionDto>, group: AttributeGroup = SPECS) =
        AttributeDto(key, AttributeType.SELECT, tr, en, options, group = group)

    private fun text(
        key: String,
        tr: String,
        en: String,
        maxLength: Int = 40,
        group: AttributeGroup = SPECS,
        suggestions: List<String> = emptyList(),
        from: String? = null,
        byValue: Map<String, List<String>> = emptyMap(),
    ) = AttributeDto(
        key, AttributeType.TEXT, tr, en, maxLength = maxLength, group = group,
        suggestions = suggestions, suggestionsFrom = from, suggestionsByValue = byValue,
    )

    private fun number(key: String, tr: String, en: String, unit: String?, min: Long, max: Long, group: AttributeGroup = SPECS) =
        AttributeDto(key, AttributeType.NUMBER, tr, en, unit = unit, min = min, max = max, group = group)

    private fun bool(key: String, tr: String, en: String, group: AttributeGroup = GENERAL) =
        AttributeDto(key, AttributeType.BOOLEAN, tr, en, group = group)

    private val other = opt("other", "Diğer", "Other")

    // ---- Shared option lists ----

    private val colors = listOf(
        opt("black", "Siyah", "Black"), opt("white", "Beyaz", "White"), opt("gray", "Gri", "Gray"),
        opt("silver", "Gümüş", "Silver"), opt("gold", "Altın", "Gold"), opt("blue", "Mavi", "Blue"),
        opt("navy", "Lacivert", "Navy"), opt("red", "Kırmızı", "Red"), opt("green", "Yeşil", "Green"),
        opt("pink", "Pembe", "Pink"), opt("purple", "Mor", "Purple"), opt("brown", "Kahverengi", "Brown"),
        opt("beige", "Bej", "Beige"), opt("yellow", "Sarı", "Yellow"), opt("orange", "Turuncu", "Orange"),
        opt("multi", "Çok renkli", "Multicolour"), other,
    )
    private val surface = listOf(
        opt("flawless", "Kusursuz", "Flawless"),
        opt("light_scratches", "Hafif çizik", "Light scratches"),
        opt("scratched", "Belirgin çizik", "Visible scratches"),
        opt("cracked", "Kırık / çatlak", "Cracked"),
    )
    private val wear = listOf(
        opt("flawless", "Kusursuz", "Flawless"),
        opt("light_wear", "Hafif kullanım izi", "Light wear"),
        opt("worn", "Belirgin kullanım izi", "Visible wear"),
        opt("damaged", "Hasarlı", "Damaged"),
    )

    val attributes: List<AttributeDto> = listOf(
        // General
        select("color", "Renk", "Color", colors, GENERAL),
        bool("warranty", "Garantisi devam ediyor", "Under warranty"),
        select(
            "box_contents",
            "Kutu ve aksesuar",
            "Box & accessories",
            listOf(
                opt("full", "Kutusu ve tüm aksesuarları var", "Box and all accessories"),
                opt("box", "Kutusu var, aksesuar eksik", "Box, some accessories missing"),
                opt("device_only", "Sadece ürün", "Item only"),
            ),
            GENERAL,
        ),
        bool("has_receipt", "Faturası / sertifikası var", "Receipt or certificate"),
        select(
            "usage_period",
            "Kullanım süresi",
            "Time in use",
            listOf(
                opt("lt1", "1 yıldan az", "Under a year"),
                opt("y1_3", "1-3 yıl", "1-3 years"),
                opt("y3_5", "3-5 yıl", "3-5 years"),
                opt("gt5", "5 yıldan fazla", "Over 5 years"),
            ),
            CONDITION,
        ),
        bool("sealed", "Ambalajı açılmamış", "Unopened", CONDITION),
        bool("tags_on", "Etiketi üzerinde, hiç kullanılmadı", "New with tags", CONDITION),
        select(
            "gender",
            "Kimin için",
            "For",
            listOf(
                opt("women", "Kadın", "Women"),
                opt("men", "Erkek", "Men"),
                opt("unisex", "Unisex"),
                opt("kids", "Çocuk", "Kids"),
            ),
            GENERAL,
        ),
        text("model", "Model", "Model", from = "phone_brand", byValue = CatalogSuggestions.phoneModels, group = GENERAL),

        // Phones and tablets
        select(
            "phone_brand",
            "Marka",
            "Brand",
            listOf(
                opt("apple", "Apple"), opt("samsung", "Samsung"), opt("xiaomi", "Xiaomi"), opt("huawei", "Huawei"),
                opt("oppo", "Oppo"), opt("realme", "Realme"), opt("google", "Google"), opt("honor", "Honor"),
                opt("tecno", "Tecno"), opt("vivo", "Vivo"), opt("oneplus", "OnePlus"), opt("nothing", "Nothing"), other,
            ),
            GENERAL,
        ),
        select("storage_gb", "Depolama", "Storage", simple("16 GB", "32 GB", "64 GB", "128 GB", "256 GB", "512 GB", "1 TB", "2 TB", "4 TB")),
        select("ram_gb", "RAM", "RAM", simple("2 GB", "3 GB", "4 GB", "6 GB", "8 GB", "12 GB", "16 GB", "24 GB", "32 GB", "64 GB", "128 GB")),
        number("battery_health", "Pil sağlığı", "Battery health", "%", 1, 100, CONDITION),
        select("screen_condition", "Ekran durumu", "Screen", surface, CONDITION),
        select("body_condition", "Kasa durumu", "Body", wear, CONDITION),
        bool("repaired", "Parça değişimi veya onarım gördü", "Repaired or parts replaced", CONDITION),
        bool("imei_registered", "IMEI kaydı var", "IMEI registered"),
        bool("dual_sim", "Çift SIM", "Dual SIM"),
        select(
            "tablet_brand",
            "Marka",
            "Brand",
            listOf(
                opt("apple", "Apple"),
                opt("samsung", "Samsung"),
                opt("lenovo", "Lenovo"),
                opt("xiaomi", "Xiaomi"),
                opt("huawei", "Huawei"),
                opt("honor", "Honor"),
                other,
            ),
            GENERAL,
        ),
        text("tablet_model", "Model", "Model", from = "tablet_brand", byValue = CatalogSuggestions.tabletModels, group = GENERAL),
        bool("cellular", "SIM kartlı (hücresel)", "Cellular"),
        bool("stylus_included", "Kalemi var", "Stylus included"),

        // Computers
        select(
            "computer_brand",
            "Marka",
            "Brand",
            listOf(
                opt("apple", "Apple"), opt("lenovo", "Lenovo"), opt("hp", "HP"), opt("dell", "Dell"), opt("asus", "Asus"),
                opt("acer", "Acer"), opt("msi", "MSI"), opt("monster", "Monster"), opt("casper", "Casper"),
                opt("huawei", "Huawei"), opt("microsoft", "Microsoft"), opt("samsung", "Samsung"), other,
            ),
            GENERAL,
        ),
        select(
            "desktop_type",
            "Tür",
            "Type",
            listOf(
                opt("prebuilt", "Hazır sistem", "Pre-built"),
                opt("custom", "Toplama sistem", "Custom build"),
                opt("all_in_one", "Hepsi bir arada", "All-in-one"),
                opt("mini", "Mini PC", "Mini PC"),
                opt("workstation", "İş istasyonu", "Workstation"),
            ),
            GENERAL,
        ),
        select(
            "cpu",
            "İşlemci",
            "Processor",
            listOf(
                opt("intel_i3", "Intel Core i3"), opt("intel_i5", "Intel Core i5"), opt("intel_i7", "Intel Core i7"),
                opt("intel_i9", "Intel Core i9"), opt("intel_ultra5", "Intel Core Ultra 5"), opt("intel_ultra7", "Intel Core Ultra 7"),
                opt("intel_ultra9", "Intel Core Ultra 9"), opt("intel_other", "Intel (diğer)", "Intel (other)"),
                opt("ryzen3", "AMD Ryzen 3"), opt("ryzen5", "AMD Ryzen 5"), opt("ryzen7", "AMD Ryzen 7"), opt("ryzen9", "AMD Ryzen 9"),
                opt("ryzen_ai", "AMD Ryzen AI"), opt("apple_m1", "Apple M1"), opt("apple_m2", "Apple M2"),
                opt("apple_m3", "Apple M3"), opt("apple_m4", "Apple M4"), opt("apple_m5", "Apple M5"),
                opt("snapdragon_x", "Snapdragon X"), other,
            ),
        ),
        text("gpu", "Ekran kartı", "Graphics", suggestions = CatalogSuggestions.gpus),
        select(
            "storage_type",
            "Disk türü",
            "Drive type",
            listOf(
                opt("ssd", "SSD"),
                opt("hdd", "HDD"),
                opt("ssd_hdd", "SSD + HDD"),
            ),
        ),
        number("screen_inch", "Ekran", "Screen", "inç", 1, 120),
        select(
            "display_brand",
            "Marka",
            "Brand",
            listOf(
                opt("samsung", "Samsung"), opt("lg", "LG"), opt("sony", "Sony"), opt("philips", "Philips"),
                opt("vestel", "Vestel"), opt("tcl", "TCL"), opt("xiaomi", "Xiaomi"), opt("dell", "Dell"), opt("asus", "Asus"),
                opt("msi", "MSI"), opt("aoc", "AOC"), opt("benq", "BenQ"), opt("lenovo", "Lenovo"), opt("hp", "HP"), other,
            ),
            GENERAL,
        ),
        select(
            "resolution",
            "Çözünürlük",
            "Resolution",
            listOf(
                opt("hd", "HD"),
                opt("fhd", "Full HD"),
                opt("qhd", "2K / QHD"),
                opt("uhd", "4K / UHD"),
                opt("8k", "8K"),
            ),
        ),
        select("refresh_rate", "Yenileme hızı", "Refresh rate", simple("60 Hz", "75 Hz", "100 Hz", "120 Hz", "144 Hz", "165 Hz", "180 Hz", "240 Hz", "360 Hz")),
        select(
            "panel_type",
            "Panel",
            "Panel",
            listOf(
                opt("ips", "IPS"),
                opt("va", "VA"),
                opt("tn", "TN"),
                opt("led", "LED"),
                opt("qled", "QLED"),
                opt("oled", "OLED"),
                opt("mini_led", "Mini LED"),
            ),
        ),
        bool("smart_tv", "Smart TV", "Smart TV"),
        bool("curved", "Kavisli ekran", "Curved"),
        select(
            "component_type",
            "Parça",
            "Part",
            listOf(
                opt("gpu", "Ekran kartı", "Graphics card"), opt("cpu", "İşlemci", "Processor"), opt("motherboard", "Anakart", "Motherboard"),
                opt("ram", "RAM"), opt("storage", "SSD / HDD"), opt("psu", "Güç kaynağı", "Power supply"),
                opt("case", "Kasa", "Case"), opt("cooling", "Soğutma", "Cooling"), other,
            ),
            GENERAL,
        ),
        text("part_model", "Model", "Model", maxLength = 50, suggestions = CatalogSuggestions.gpus, group = GENERAL),

        // TV, audio, gaming, cameras, wearables
        select(
            "audio_type",
            "Tür",
            "Type",
            listOf(
                opt("headphones", "Kulak üstü kulaklık", "Headphones"),
                opt("earbuds", "Kablosuz kulak içi", "Earbuds"),
                opt("speaker", "Hoparlör", "Speaker"),
                opt("soundbar", "Soundbar"),
                opt("hifi", "Müzik seti / Amfi", "Hi-fi / Amplifier"),
                opt("turntable", "Pikap", "Turntable"),
                opt("microphone", "Mikrofon", "Microphone"),
                other,
            ),
            GENERAL,
        ),
        select(
            "audio_brand",
            "Marka",
            "Brand",
            listOf(
                opt("apple", "Apple"), opt("sony", "Sony"), opt("jbl", "JBL"), opt("bose", "Bose"), opt("samsung", "Samsung"),
                opt("marshall", "Marshall"), opt("sennheiser", "Sennheiser"), opt("beats", "Beats"), opt("xiaomi", "Xiaomi"),
                opt("anker", "Anker / Soundcore"), opt("philips", "Philips"), opt("harman", "Harman Kardon"), other,
            ),
            GENERAL,
        ),
        bool("wireless", "Kablosuz", "Wireless"),
        bool("noise_cancelling", "Aktif gürültü engelleme", "Noise cancelling"),
        select(
            "console_platform",
            "Platform",
            "Platform",
            listOf(
                opt("playstation", "PlayStation"),
                opt("xbox", "Xbox"),
                opt("nintendo", "Nintendo"),
                opt("pc", "PC / El konsolu", "PC / Handheld"),
                other,
            ),
            GENERAL,
        ),
        select(
            "gaming_type",
            "Ürün",
            "Item",
            listOf(
                opt("console", "Konsol", "Console"),
                opt("game", "Oyun", "Game"),
                opt("controller", "Kol", "Controller"),
                opt("vr", "VR", "VR"),
                opt("accessory", "Aksesuar", "Accessory"),
            ),
            GENERAL,
        ),
        text("console_model", "Model", "Model", from = "console_platform", byValue = CatalogSuggestions.consoleModels, group = GENERAL),
        bool("disc_edition", "Diskli sürüm", "Disc edition"),
        number("controller_count", "Kol sayısı", "Controllers", null, 0, 8),
        select(
            "camera_type",
            "Tür",
            "Type",
            listOf(
                opt("mirrorless", "Aynasız", "Mirrorless"),
                opt("dslr", "DSLR"),
                opt("compact", "Kompakt", "Compact"),
                opt("action", "Aksiyon kamerası", "Action camera"),
                opt("drone", "Drone"),
                opt("lens", "Lens"),
                opt("film", "Analog / Film", "Film"),
                other,
            ),
            GENERAL,
        ),
        select(
            "camera_brand",
            "Marka",
            "Brand",
            listOf(
                opt("canon", "Canon"), opt("nikon", "Nikon"), opt("sony", "Sony"), opt("fujifilm", "Fujifilm"),
                opt("panasonic", "Panasonic"), opt("olympus", "OM System / Olympus"), opt("leica", "Leica"),
                opt("gopro", "GoPro"), opt("dji", "DJI"), opt("insta360", "Insta360"), other,
            ),
            GENERAL,
        ),
        number("shutter_count", "Deklanşör sayısı", "Shutter count", null, 0, 2_000_000, CONDITION),
        select(
            "wearable_brand",
            "Marka",
            "Brand",
            listOf(
                opt("apple", "Apple"),
                opt("samsung", "Samsung"),
                opt("huawei", "Huawei"),
                opt("xiaomi", "Xiaomi"),
                opt("garmin", "Garmin"),
                opt("amazfit", "Amazfit"),
                opt("honor", "Honor"),
                other,
            ),
            GENERAL,
        ),
        text("watch_model", "Model", "Model", from = "wearable_brand", byValue = CatalogSuggestions.watchModels, group = GENERAL),
        select(
            "smart_home_type",
            "Tür",
            "Type",
            listOf(
                opt("router", "Modem / Router"),
                opt("mesh", "Mesh Wi-Fi"),
                opt("camera", "Güvenlik kamerası", "Security camera"),
                opt("plug_bulb", "Akıllı priz / ampul", "Smart plug / bulb"),
                opt("assistant", "Akıllı hoparlör", "Smart speaker"),
                opt("tv_box", "TV box / Media player"),
                other,
            ),
            GENERAL,
        ),
        select(
            "accessory_type",
            "Tür",
            "Type",
            listOf(
                opt("charger", "Şarj aleti / kablo", "Charger / cable"),
                opt("case", "Kılıf", "Case"),
                opt("powerbank", "Powerbank"),
                opt("keyboard_mouse", "Klavye / Mouse", "Keyboard / mouse"),
                opt("storage", "USB bellek / harici disk", "USB / external drive"),
                opt("screen_protector", "Ekran koruyucu", "Screen protector"),
                other,
            ),
            GENERAL,
        ),

        // Home
        select(
            "furniture_type",
            "Tür",
            "Type",
            listOf(
                opt("sofa", "Koltuk", "Sofa"), opt("corner_sofa", "Köşe koltuk", "Corner sofa"), opt("bed", "Yatak / Baza", "Bed"),
                opt("wardrobe", "Dolap / Gardırop", "Wardrobe"), opt("table", "Masa", "Table"), opt("dining_set", "Yemek odası takımı", "Dining set"),
                opt("chair", "Sandalye", "Chair"), opt("armchair", "Berjer", "Armchair"), opt("coffee_table", "Sehpa", "Coffee table"),
                opt("shelf", "Raf / Kitaplık", "Shelf"), opt("tv_unit", "TV ünitesi", "TV unit"), opt("desk", "Çalışma masası", "Desk"),
                opt("dresser", "Şifonyer / Komodin", "Dresser"), other,
            ),
            GENERAL,
        ),
        select(
            "material",
            "Malzeme",
            "Material",
            listOf(
                opt("wood", "Ahşap / Masif", "Solid wood"), opt("mdf", "MDF / Suntalam", "MDF"), opt("metal", "Metal"),
                opt("fabric", "Kumaş", "Fabric"), opt("leather", "Deri", "Leather"), opt("glass", "Cam", "Glass"),
                opt("marble", "Mermer", "Marble"), opt("rattan", "Hasır / Rattan", "Rattan"), opt("plastic", "Plastik", "Plastic"), other,
            ),
        ),
        text("dimensions", "Ölçüler", "Dimensions", maxLength = 30),
        number("seats", "Oturma kapasitesi", "Seats", "kişilik", 1, 12),
        bool("disassembled", "Sökülmüş, taşımaya hazır", "Disassembled for moving", CONDITION),
        select(
            "decor_type",
            "Tür",
            "Type",
            listOf(
                opt("carpet", "Halı / Kilim", "Rug"),
                opt("mirror", "Ayna", "Mirror"),
                opt("painting", "Tablo", "Painting"),
                opt("vase", "Vazo", "Vase"),
                opt("curtain", "Perde", "Curtain"),
                opt("clock", "Duvar saati", "Wall clock"),
                opt("plant", "Yapay çiçek / bitki", "Artificial plant"),
                other,
            ),
            GENERAL,
        ),
        select(
            "kitchen_type",
            "Tür",
            "Type",
            listOf(
                opt("cookware", "Tencere / Tava", "Cookware"),
                opt("dinnerware", "Yemek takımı", "Dinnerware"),
                opt("glassware", "Bardak", "Glassware"),
                opt("cutlery", "Çatal-bıçak", "Cutlery"),
                opt("tea_coffee", "Çay / kahve takımı", "Tea & coffee set"),
                opt("storage", "Saklama kabı", "Food storage"),
                other,
            ),
            GENERAL,
        ),
        text("home_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.kitchenBrands, group = GENERAL),
        select(
            "lighting_type",
            "Tür",
            "Type",
            listOf(
                opt("chandelier", "Avize", "Chandelier"),
                opt("floor", "Lambader", "Floor lamp"),
                opt("table", "Masa / gece lambası", "Table lamp"),
                opt("wall", "Aplik", "Wall light"),
                opt("ceiling", "Tavan / Plafonyer", "Ceiling light"),
                other,
            ),
            GENERAL,
        ),
        select(
            "textile_type",
            "Tür",
            "Type",
            listOf(
                opt("bedding", "Nevresim takımı", "Bedding"),
                opt("duvet", "Yorgan", "Duvet"),
                opt("blanket", "Battaniye / Pike", "Blanket"),
                opt("towel", "Havlu", "Towel"),
                opt("pillow", "Yastık", "Pillow"),
                opt("tablecloth", "Masa örtüsü", "Tablecloth"),
                other,
            ),
            GENERAL,
        ),
        select(
            "bed_size",
            "Boyut",
            "Size",
            listOf(
                opt("single", "Tek kişilik", "Single"),
                opt("double", "Çift kişilik", "Double"),
                opt("king", "King size"),
            ),
        ),

        // Appliances
        select(
            "appliance_type",
            "Tür",
            "Type",
            listOf(
                opt("fridge", "Buzdolabı", "Fridge"), opt("washer", "Çamaşır makinesi", "Washing machine"),
                opt("dishwasher", "Bulaşık makinesi", "Dishwasher"), opt("dryer", "Kurutma makinesi", "Dryer"),
                opt("oven", "Fırın", "Oven"), opt("cooktop", "Ocak", "Cooktop"), opt("hood", "Davlumbaz / Aspiratör", "Cooker hood"),
                opt("freezer", "Derin dondurucu", "Freezer"), opt("built_in_set", "Ankastre set", "Built-in set"),
                opt("ac", "Klima", "Air conditioner"), other,
            ),
            GENERAL,
        ),
        select(
            "appliance_brand",
            "Marka",
            "Brand",
            listOf(
                opt("arcelik", "Arçelik"), opt("beko", "Beko"), opt("bosch", "Bosch"), opt("siemens", "Siemens"),
                opt("vestel", "Vestel"), opt("samsung", "Samsung"), opt("lg", "LG"), opt("profilo", "Profilo"),
                opt("altus", "Altus"), opt("regal", "Regal"), opt("electrolux", "Electrolux"), opt("miele", "Miele"),
                opt("philips", "Philips"), opt("dyson", "Dyson"), opt("tefal", "Tefal"), opt("xiaomi", "Xiaomi"),
                opt("delonghi", "De'Longhi"), opt("braun", "Braun"), opt("fakir", "Fakir"), opt("arzum", "Arzum"),
                opt("karaca", "Karaca"), opt("roborock", "Roborock"), other,
            ),
            GENERAL,
        ),
        select("energy_class", "Enerji sınıfı", "Energy class", simple("A+++", "A++", "A+", "A", "B", "C", "D", "E", "F")),
        number("capacity_kg", "Kapasite", "Capacity", "kg", 1, 30),
        bool("built_in", "Ankastre", "Built-in"),
        select(
            "small_appliance_type",
            "Tür",
            "Type",
            listOf(
                opt("vacuum", "Süpürge", "Vacuum"), opt("robot_vacuum", "Robot süpürge", "Robot vacuum"),
                opt("coffee", "Kahve makinesi", "Coffee machine"), opt("airfryer", "Airfryer"),
                opt("blender", "Blender / Mutfak robotu", "Blender / food processor"), opt("iron", "Ütü", "Iron"),
                opt("toaster", "Tost makinesi", "Toaster"), opt("kettle", "Kettle / Çay makinesi", "Kettle / tea maker"),
                opt("microwave", "Mikrodalga", "Microwave"), other,
            ),
            GENERAL,
        ),
        select(
            "climate_type",
            "Tür",
            "Type",
            listOf(
                opt("ac", "Klima", "Air conditioner"),
                opt("heater", "Isıtıcı", "Heater"),
                opt("fan", "Vantilatör", "Fan"),
                opt("dehumidifier", "Nem alma", "Dehumidifier"),
                opt("air_purifier", "Hava temizleyici", "Air purifier"),
                opt("stove", "Soba", "Stove"),
                other,
            ),
            GENERAL,
        ),
        number("btu", "Kapasite", "Capacity", "BTU", 1_000, 60_000),

        // Fashion
        select(
            "women_clothing_type",
            "Ürün",
            "Item",
            listOf(
                opt("dress", "Elbise", "Dress"), opt("top", "Bluz / Tişört", "Top"), opt("shirt", "Gömlek", "Shirt"),
                opt("pants", "Pantolon", "Trousers"), opt("jeans", "Kot", "Jeans"), opt("skirt", "Etek", "Skirt"),
                opt("jacket", "Ceket / Mont", "Jacket / Coat"), opt("coat", "Kaban / Trençkot", "Overcoat"),
                opt("knit", "Triko / Kazak", "Knitwear"), opt("suit", "Takım", "Suit"), opt("sportswear", "Spor giyim", "Sportswear"),
                opt("modest", "Tesettür giyim", "Modest wear"), opt("swimwear", "Mayo / Bikini", "Swimwear"),
                opt("evening", "Abiye", "Evening wear"), other,
            ),
            GENERAL,
        ),
        select(
            "men_clothing_type",
            "Ürün",
            "Item",
            listOf(
                opt("shirt", "Gömlek", "Shirt"), opt("tshirt", "Tişört", "T-shirt"), opt("sweatshirt", "Sweatshirt"),
                opt("pants", "Pantolon", "Trousers"), opt("jeans", "Kot", "Jeans"), opt("jacket", "Ceket / Mont", "Jacket / Coat"),
                opt("coat", "Kaban", "Overcoat"), opt("suit", "Takım elbise", "Suit"), opt("knit", "Triko / Kazak", "Knitwear"),
                opt("sportswear", "Spor giyim", "Sportswear"), opt("shorts", "Şort", "Shorts"), other,
            ),
            GENERAL,
        ),
        select(
            "clothing_size",
            "Beden",
            "Size",
            simple("XXS", "XS", "S", "M", "L", "XL", "XXL", "3XL", "4XL", "34", "36", "38", "40", "42", "44", "46", "48", "50"),
        ),
        select("shoe_size", "Numara", "Size", simple(*(34..48).map { it.toString() }.toTypedArray())),
        select(
            "shoe_type",
            "Tür",
            "Type",
            listOf(
                opt("sneaker", "Sneaker"),
                opt("sports", "Spor / Koşu", "Running"),
                opt("boots", "Bot / Çizme", "Boots"),
                opt("heels", "Topuklu", "Heels"),
                opt("flats", "Babet", "Flats"),
                opt("sandals", "Sandalet / Terlik", "Sandals"),
                opt("formal", "Klasik", "Formal"),
                other,
            ),
            GENERAL,
        ),
        text("fashion_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.fashionBrands, group = GENERAL),
        select(
            "fabric",
            "Kumaş",
            "Fabric",
            listOf(
                opt("cotton", "Pamuk", "Cotton"), opt("linen", "Keten", "Linen"), opt("wool", "Yün", "Wool"),
                opt("cashmere", "Kaşmir", "Cashmere"), opt("leather", "Deri", "Leather"), opt("denim", "Kot", "Denim"),
                opt("silk", "İpek", "Silk"), opt("polyester", "Polyester"), opt("viscose", "Viskon", "Viscose"), other,
            ),
        ),
        select(
            "bag_type",
            "Tür",
            "Type",
            listOf(
                opt("handbag", "El çantası", "Handbag"),
                opt("shoulder", "Omuz çantası", "Shoulder bag"),
                opt("crossbody", "Çapraz çanta", "Crossbody"),
                opt("backpack", "Sırt çantası", "Backpack"),
                opt("clutch", "Portföy", "Clutch"),
                opt("wallet", "Cüzdan", "Wallet"),
                opt("luggage", "Valiz", "Luggage"),
                other,
            ),
            GENERAL,
        ),
        select(
            "jewelry_type",
            "Ürün",
            "Item",
            listOf(
                opt("watch", "Saat", "Watch"),
                opt("necklace", "Kolye", "Necklace"),
                opt("earrings", "Küpe", "Earrings"),
                opt("bracelet", "Bileklik", "Bracelet"),
                opt("ring", "Yüzük", "Ring"),
                opt("set", "Set"),
                other,
            ),
            GENERAL,
        ),
        select(
            "jewelry_material",
            "Malzeme",
            "Material",
            listOf(
                opt("gold", "Altın", "Gold"),
                opt("silver", "Gümüş", "Silver"),
                opt("steel", "Çelik", "Steel"),
                opt("plated", "Kaplama", "Plated"),
                opt("leather", "Deri", "Leather"),
                other,
            ),
        ),
        select(
            "fashion_accessory_type",
            "Ürün",
            "Item",
            listOf(
                opt("sunglasses", "Güneş gözlüğü", "Sunglasses"),
                opt("hat", "Şapka / Bere", "Hat"),
                opt("belt", "Kemer", "Belt"),
                opt("scarf", "Şal / Atkı", "Scarf"),
                opt("tie", "Kravat", "Tie"),
                other,
            ),
            GENERAL,
        ),

        // Baby and kids
        select(
            "kids_age",
            "Yaş grubu",
            "Age group",
            listOf(
                opt("0-6m", "0-6 ay", "0-6 months"),
                opt("6-12m", "6-12 ay", "6-12 months"),
                opt("1-2y", "1-2 yaş", "1-2 years"),
                opt("3-5y", "3-5 yaş", "3-5 years"),
                opt("6-9y", "6-9 yaş", "6-9 years"),
                opt("10y+", "10 yaş ve üzeri", "10+ years"),
            ),
            GENERAL,
        ),
        select(
            "stroller_type",
            "Tür",
            "Type",
            listOf(
                opt("full", "Bebek arabası", "Pram"),
                opt("buggy", "Puset", "Buggy"),
                opt("travel", "Travel sistem", "Travel system"),
                opt("car_seat", "Oto koltuğu", "Car seat"),
                opt("carrier", "Ana kucağı / Kanguru", "Carrier"),
                other,
            ),
            GENERAL,
        ),
        text("kids_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.kidsBrands, group = GENERAL),
        select(
            "nursery_type",
            "Tür",
            "Type",
            listOf(
                opt("crib", "Beşik / Karyola", "Crib"),
                opt("playpen", "Park yatak", "Playpen"),
                opt("high_chair", "Mama sandalyesi", "High chair"),
                opt("wardrobe", "Dolap", "Wardrobe"),
                opt("changing", "Alt açma ünitesi", "Changing unit"),
                other,
            ),
            GENERAL,
        ),
        select(
            "toy_type",
            "Tür",
            "Type",
            listOf(
                opt("construction", "Yapı oyuncağı / LEGO", "Building sets"),
                opt("doll", "Bebek / Peluş", "Dolls & plush"),
                opt("vehicle", "Araç / Pist", "Vehicles"),
                opt("puzzle", "Yapboz", "Puzzle"),
                opt("educational", "Eğitici", "Educational"),
                opt("outdoor", "Bahçe / Dış mekân", "Outdoor"),
                opt("ride_on", "Akülü araba / Bisiklet", "Ride-on"),
                other,
            ),
            GENERAL,
        ),
        select(
            "care_type",
            "Tür",
            "Type",
            listOf(
                opt("bottle", "Biberon", "Bottle"),
                opt("pump", "Göğüs pompası", "Breast pump"),
                opt("sterilizer", "Sterilizatör", "Sterilizer"),
                opt("monitor", "Bebek telsizi / kamerası", "Baby monitor"),
                opt("bath", "Banyo", "Bath"),
                other,
            ),
            GENERAL,
        ),

        // Sports
        select(
            "bike_type",
            "Tür",
            "Type",
            listOf(
                opt("mountain", "Dağ", "Mountain"),
                opt("road", "Yol", "Road"),
                opt("city", "Şehir", "City"),
                opt("gravel", "Gravel"),
                opt("kids", "Çocuk", "Kids"),
                opt("folding", "Katlanır", "Folding"),
                opt("scooter", "Scooter"),
                other,
            ),
            GENERAL,
        ),
        select("wheel_size", "Jant", "Wheel size", simple("12\"", "16\"", "20\"", "24\"", "26\"", "27,5\"", "28\"", "29\"")),
        select("frame_size", "Kadro", "Frame size", simple("XS", "S", "M", "L", "XL")),
        number("gears", "Vites", "Gears", null, 1, 36),
        select(
            "brake_type",
            "Fren",
            "Brakes",
            listOf(
                opt("rim", "V-fren", "Rim"),
                opt("mechanical_disc", "Mekanik disk", "Mechanical disc"),
                opt("hydraulic_disc", "Hidrolik disk", "Hydraulic disc"),
            ),
        ),
        text("bike_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.bikeBrands, group = GENERAL),
        bool("electric", "Elektrikli", "Electric"),
        number("range_km", "Menzil", "Range", "km", 1, 300),
        select(
            "fitness_type",
            "Tür",
            "Type",
            listOf(
                opt("treadmill", "Koşu bandı", "Treadmill"),
                opt("bike", "Kondisyon bisikleti", "Exercise bike"),
                opt("weights", "Ağırlık / Dambıl", "Weights"),
                opt("bench", "Ağırlık sehpası", "Bench"),
                opt("mat", "Mat / Yoga", "Mat / yoga"),
                opt("station", "Fitness istasyonu", "Home gym"),
                other,
            ),
            GENERAL,
        ),
        select(
            "camping_type",
            "Tür",
            "Type",
            listOf(
                opt("tent", "Çadır", "Tent"),
                opt("sleeping_bag", "Uyku tulumu", "Sleeping bag"),
                opt("backpack", "Sırt çantası", "Backpack"),
                opt("stove", "Ocak / Pişirme", "Stove"),
                opt("furniture", "Kamp mobilyası", "Camp furniture"),
                other,
            ),
            GENERAL,
        ),
        number("capacity_people", "Kapasite", "Capacity", "kişilik", 1, 12),
        select(
            "sport_type",
            "Spor",
            "Sport",
            listOf(
                opt("football", "Futbol", "Football"),
                opt("basketball", "Basketbol", "Basketball"),
                opt("volleyball", "Voleybol", "Volleyball"),
                opt("tennis", "Tenis", "Tennis"),
                opt("table_tennis", "Masa tenisi", "Table tennis"),
                opt("badminton", "Badminton"),
                other,
            ),
            GENERAL,
        ),
        select(
            "winter_water_type",
            "Tür",
            "Type",
            listOf(
                opt("ski", "Kayak", "Ski"),
                opt("snowboard", "Snowboard"),
                opt("skates", "Paten", "Skates"),
                opt("surf", "Sörf / SUP", "Surf / SUP"),
                opt("diving", "Dalış", "Diving"),
                opt("swimming", "Yüzme", "Swimming"),
                other,
            ),
            GENERAL,
        ),
        select(
            "fishing_type",
            "Tür",
            "Type",
            listOf(
                opt("rod", "Olta kamışı", "Rod"),
                opt("reel", "Makine", "Reel"),
                opt("lure", "Yem / Suni yem", "Lures"),
                opt("gear", "Ekipman", "Gear"),
                other,
            ),
            GENERAL,
        ),

        // Hobbies
        select(
            "book_genre",
            "Tür",
            "Genre",
            listOf(
                opt("novel", "Roman", "Novel"), opt("non_fiction", "İnceleme / Araştırma", "Non-fiction"),
                opt("kids", "Çocuk", "Children's"), opt("textbook", "Ders / Sınav", "Textbook / Exam"),
                opt("comic", "Çizgi roman", "Comics"), opt("magazine", "Dergi", "Magazine"), opt("history", "Tarih", "History"),
                opt("self_help", "Kişisel gelişim", "Self-help"), other,
            ),
            GENERAL,
        ),
        select(
            "language",
            "Dil",
            "Language",
            listOf(
                opt("tr", "Türkçe", "Turkish"),
                opt("en", "İngilizce", "English"),
                opt("de", "Almanca", "German"),
                opt("fr", "Fransızca", "French"),
                other,
            ),
        ),
        text("author", "Yazar", "Author", maxLength = 60, group = GENERAL),
        select(
            "instrument_type",
            "Enstrüman",
            "Instrument",
            listOf(
                opt("guitar", "Akustik / Klasik gitar", "Acoustic guitar"), opt("electric_guitar", "Elektro gitar", "Electric guitar"),
                opt("bass", "Bas gitar", "Bass"), opt("piano", "Piyano / Klavye", "Piano / Keyboard"), opt("baglama", "Bağlama"),
                opt("violin", "Keman", "Violin"), opt("drums", "Davul / Bateri", "Drums"), opt("wind", "Üflemeli", "Wind"),
                opt("ud", "Ud"), opt("amp", "Amfi / Efekt", "Amp / Effects"), other,
            ),
            GENERAL,
        ),
        text("instrument_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.instrumentBrands, group = GENERAL),
        bool("has_case", "Çantası / kılıfı var", "Comes with a case"),
        select(
            "media_type",
            "Tür",
            "Type",
            listOf(
                opt("vinyl", "Plak", "Vinyl"),
                opt("cd", "CD"),
                opt("dvd", "DVD / Blu-ray"),
                opt("cassette", "Kaset", "Cassette"),
                opt("player", "Pikap / Çalar", "Player"),
                other,
            ),
            GENERAL,
        ),
        select(
            "collectible_type",
            "Tür",
            "Type",
            listOf(
                opt("coins", "Madeni para", "Coins"),
                opt("stamps", "Pul", "Stamps"),
                opt("figures", "Figür", "Figures"),
                opt("cards", "Kart", "Cards"),
                opt("antique", "Antika", "Antique"),
                opt("art", "Sanat eseri", "Art"),
                other,
            ),
            GENERAL,
        ),
        select(
            "craft_type",
            "Tür",
            "Type",
            listOf(
                opt("paint", "Boya / Tuval", "Paint / canvas"),
                opt("knitting", "Örgü", "Knitting"),
                opt("sewing", "Dikiş", "Sewing"),
                opt("model", "Maket", "Model kits"),
                other,
            ),
            GENERAL,
        ),
        select(
            "game_type",
            "Tür",
            "Type",
            listOf(
                opt("board", "Kutu oyunu", "Board game"),
                opt("puzzle", "Yapboz", "Jigsaw"),
                opt("cards", "Kart oyunu", "Card game"),
                opt("classic", "Satranç / Tavla / Okey", "Chess / backgammon / okey"),
                other,
            ),
            GENERAL,
        ),
        bool("complete", "Parçaları tam", "Complete"),

        // DIY and garden
        select(
            "tool_type",
            "Tür",
            "Type",
            listOf(
                opt("drill", "Matkap", "Drill"), opt("driver", "Vidalama", "Screwdriver"), opt("grinder", "Taşlama / Spiral", "Grinder"),
                opt("saw", "Testere", "Saw"), opt("sander", "Zımpara", "Sander"), opt("welder", "Kaynak makinesi", "Welder"),
                opt("compressor", "Kompresör", "Compressor"), opt("hand", "El aleti seti", "Hand tools"),
                opt("measuring", "Ölçüm aleti", "Measuring"), other,
            ),
            GENERAL,
        ),
        select(
            "power_source",
            "Güç",
            "Power",
            listOf(
                opt("corded", "Kablolu", "Corded"),
                opt("battery", "Akülü", "Battery"),
                opt("manual", "Manuel", "Manual"),
                opt("petrol", "Benzinli", "Petrol"),
            ),
        ),
        text("tool_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.toolBrands, group = GENERAL),
        number("voltage", "Voltaj", "Voltage", "V", 1, 400),
        select(
            "garden_type",
            "Tür",
            "Type",
            listOf(
                opt("mower", "Çim biçme", "Lawn mower"),
                opt("trimmer", "Tırpan", "Trimmer"),
                opt("watering", "Hortum / Sulama", "Watering"),
                opt("furniture", "Bahçe mobilyası", "Garden furniture"),
                opt("bbq", "Mangal / Barbekü", "BBQ"),
                opt("pots", "Saksı", "Pots"),
                other,
            ),
            GENERAL,
        ),
        select(
            "building_material_type",
            "Tür",
            "Type",
            listOf(
                opt("tile", "Fayans / Seramik", "Tiles"),
                opt("flooring", "Parke", "Flooring"),
                opt("paint", "Boya", "Paint"),
                opt("door_window", "Kapı / Pencere", "Doors / windows"),
                opt("plumbing", "Tesisat / Musluk", "Plumbing"),
                opt("electrical", "Elektrik malzemesi", "Electrical"),
                other,
            ),
            GENERAL,
        ),

        // Pets
        select(
            "pet_type",
            "Hayvan",
            "Pet",
            listOf(
                opt("cat", "Kedi", "Cat"),
                opt("dog", "Köpek", "Dog"),
                opt("bird", "Kuş", "Bird"),
                opt("fish", "Balık", "Fish"),
                opt("rodent", "Kemirgen", "Small animals"),
                other,
            ),
            GENERAL,
        ),
        select(
            "pet_supply_type",
            "Ürün",
            "Item",
            listOf(
                opt("cage", "Kafes", "Cage"), opt("carrier", "Taşıma çantası", "Carrier"), opt("bed", "Yatak", "Bed"),
                opt("bowl", "Mama / su kabı", "Bowl"), opt("leash", "Tasma", "Leash"), opt("litter", "Kum kabı", "Litter box"),
                opt("toy", "Oyuncak", "Toy"), opt("scratcher", "Tırmalama", "Scratcher"), other,
            ),
            GENERAL,
        ),
        select("pet_size", "Boyut", "Size", listOf(opt("s", "Küçük", "Small"), opt("m", "Orta", "Medium"), opt("l", "Büyük", "Large"))),
        number("capacity_l", "Hacim", "Volume", "L", 1, 2_000),

        // Beauty
        select(
            "beauty_device_type",
            "Tür",
            "Type",
            listOf(
                opt("hair_dryer", "Saç kurutma", "Hair dryer"),
                opt("straightener", "Düzleştirici", "Straightener"),
                opt("curler", "Maşa", "Curler"),
                opt("epilator", "Epilatör / IPL", "Epilator / IPL"),
                opt("shaver", "Tıraş makinesi", "Shaver"),
                opt("skin", "Cilt bakım cihazı", "Skincare device"),
                other,
            ),
            GENERAL,
        ),
        text("fragrance_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.fragranceBrands, group = GENERAL),
        number("volume_ml", "Hacim", "Volume", "ml", 1, 1_000),
        number("remaining_percent", "Kalan miktar", "Remaining", "%", 1, 100, CONDITION),
        select(
            "cosmetics_type",
            "Tür",
            "Type",
            listOf(
                opt("makeup", "Makyaj", "Makeup"),
                opt("skincare", "Cilt bakımı", "Skincare"),
                opt("haircare", "Saç bakımı", "Haircare"),
                opt("nail", "Tırnak", "Nails"),
                other,
            ),
            GENERAL,
        ),
        text("expiry", "Son kullanma", "Best before", maxLength = 10, group = CONDITION),

        // Car parts
        text("tire_size", "Ebat", "Size", maxLength = 20, suggestions = listOf("205/55 R16", "195/65 R15", "225/45 R17", "215/55 R17", "185/65 R15", "225/40 R18")),
        select(
            "tire_season",
            "Mevsim",
            "Season",
            listOf(
                opt("summer", "Yaz", "Summer"),
                opt("winter", "Kış", "Winter"),
                opt("all_season", "4 mevsim", "All season"),
            ),
        ),
        text("tire_brand", "Marka", "Brand", maxLength = 30, suggestions = CatalogSuggestions.tireBrands, group = GENERAL),
        number("tire_count", "Adet", "Quantity", null, 1, 8),
        number("production_year", "Üretim yılı", "Production year", null, 2000, 2030, CONDITION),
        number("tread_mm", "Diş derinliği", "Tread depth", "mm", 0, 12, CONDITION),
        bool("with_rims", "Jantlı", "With rims"),
        select(
            "car_electronics_type",
            "Tür",
            "Type",
            listOf(
                opt("stereo", "Teyp / Multimedya", "Stereo / Multimedia"),
                opt("dashcam", "Araç kamerası", "Dashcam"),
                opt("speaker", "Hoparlör / Amfi", "Speakers / amp"),
                opt("nav", "Navigasyon", "Navigation"),
                other,
            ),
            GENERAL,
        ),
        text("compatible_with", "Uyumlu araç", "Fits", maxLength = 40),
        select(
            "moto_gear_type",
            "Ürün",
            "Item",
            listOf(
                opt("helmet", "Kask", "Helmet"),
                opt("jacket", "Mont", "Jacket"),
                opt("gloves", "Eldiven", "Gloves"),
                opt("boots", "Bot", "Boots"),
                opt("intercom", "İnterkom", "Intercom"),
                other,
            ),
            GENERAL,
        ),

        // Office
        select(
            "office_furniture_type",
            "Tür",
            "Type",
            listOf(
                opt("chair", "Ofis koltuğu", "Office chair"),
                opt("desk", "Çalışma masası", "Desk"),
                opt("cabinet", "Dosya dolabı", "Filing cabinet"),
                opt("meeting", "Toplantı masası", "Meeting table"),
                other,
            ),
            GENERAL,
        ),
        select(
            "office_device_type",
            "Tür",
            "Type",
            listOf(
                opt("inkjet", "Mürekkep püskürtmeli yazıcı", "Inkjet printer"),
                opt("laser", "Lazer yazıcı", "Laser printer"),
                opt("multifunction", "Çok fonksiyonlu yazıcı", "Multifunction printer"),
                opt("scanner", "Tarayıcı", "Scanner"),
                opt("projector", "Projeksiyon", "Projector"),
                opt("shredder", "Evrak imha", "Shredder"),
                other,
            ),
            GENERAL,
        ),
    )

    // ---- Categories ----

    /** `"key!"` required (and filterable), `"key*"` filterable, `"key^"` shown on cards; flags combine (`"storage_gb!^"`). */
    private fun attrs(vararg keys: String): List<CategoryAttributeDto> = keys.map { raw ->
        val flags = raw.takeLastWhile { it in "!*^" }
        val key = raw.dropLast(flags.length)
        CategoryAttributeDto(key, required = '!' in flags, filterable = '!' in flags || '*' in flags, highlight = '^' in flags)
    }

    private var order = 0
    private fun top(id: String, tr: String, en: String, icon: String) = CategoryDto(id, null, tr, en, icon, order++)
    private fun leaf(parent: String, id: String, tr: String, en: String, attributes: List<CategoryAttributeDto>, vararg keywords: String) =
        CategoryDto("$parent.$id", parent, tr, en, sortOrder = order++, attributes = attributes, keywords = keywords.toList())

    val categories: List<CategoryDto> = buildList {
        add(top("electronics", "Elektronik", "Electronics", "devices"))
        add(
            leaf(
                "electronics", "phones", "Cep Telefonu", "Mobile phones",
                attrs(
                    "phone_brand!", "model!^", "storage_gb!^", "ram_gb*^", "color*", "battery_health*", "screen_condition*",
                    "body_condition", "repaired", "imei_registered*", "dual_sim", "box_contents", "warranty*",
                ),
                "telefon", "iphone", "samsung", "galaxy", "xiaomi", "redmi", "cep", "huawei", "pixel", "oppo", "realme", "honor", "poco",
            ),
        )
        add(
            leaf(
                "electronics", "tablets", "Tablet", "Tablets",
                attrs(
                    "tablet_brand!", "tablet_model^", "storage_gb*^", "ram_gb", "cellular*", "stylus_included", "screen_condition*",
                    "battery_health", "box_contents", "warranty*",
                ),
                "tablet", "ipad", "tab", "matepad", "e-kitap okuyucu", "kindle",
            ),
        )
        add(
            leaf(
                "electronics", "computers", "Dizüstü Bilgisayar", "Laptops",
                attrs(
                    "computer_brand!", "model", "cpu*^", "ram_gb*^", "storage_gb*^", "storage_type", "gpu*", "screen_inch*",
                    "battery_health", "screen_condition", "box_contents", "warranty*",
                ),
                "laptop", "dizüstü", "notebook", "macbook", "ultrabook", "thinkpad", "zenbook", "oyun bilgisayarı",
            ),
        )
        add(
            leaf(
                "electronics", "desktops", "Masaüstü Bilgisayar", "Desktop computers",
                attrs("desktop_type!", "computer_brand*", "cpu*^", "ram_gb*^", "storage_gb*", "storage_type", "gpu*^", "warranty*"),
                "masaüstü", "pc", "imac", "mac mini", "kasa", "oyun pc", "toplama",
            ),
        )
        add(
            leaf(
                "electronics", "monitors", "Monitör", "Monitors",
                attrs("display_brand*", "screen_inch!^", "resolution*^", "refresh_rate*^", "panel_type*", "curved", "box_contents", "warranty*"),
                "monitör", "oyuncu monitörü", "144hz", "ekran",
            ),
        )
        add(
            leaf(
                "electronics", "components", "Bilgisayar Bileşenleri", "Computer parts",
                attrs("component_type!^", "part_model^", "box_contents", "warranty*"),
                "ekran kartı", "işlemci", "anakart", "ram", "ssd", "güç kaynağı", "rtx", "radeon", "nvme",
            ),
        )
        add(
            leaf(
                "electronics", "tv_audio", "Televizyon ve Projeksiyon", "TVs & projectors",
                attrs("display_brand*", "screen_inch*^", "resolution*^", "panel_type*", "smart_tv*", "box_contents", "warranty*"),
                "televizyon", "tv", "projeksiyon", "projektör", "smart tv", "oled tv",
            ),
        )
        add(
            leaf(
                "electronics", "audio", "Kulaklık ve Ses Sistemi", "Headphones & audio",
                attrs("audio_type!^", "audio_brand*^", "model", "wireless*", "noise_cancelling*", "box_contents", "warranty"),
                "kulaklık", "airpods", "hoparlör", "soundbar", "amfi", "müzik seti", "bluetooth hoparlör", "jbl", "marshall",
            ),
        )
        add(
            leaf(
                "electronics", "gaming", "Oyun ve Konsol", "Gaming",
                attrs(
                    "console_platform!",
                    "gaming_type*",
                    "console_model^",
                    "storage_gb",
                    "disc_edition",
                    "controller_count",
                    "box_contents",
                    "warranty*",
                ),
                "playstation", "ps5", "ps4", "xbox", "nintendo", "switch", "konsol", "oyun", "joystick", "steam deck",
            ),
        )
        add(
            leaf(
                "electronics", "cameras", "Fotoğraf, Kamera ve Drone", "Cameras & drones",
                attrs("camera_type!", "camera_brand*^", "model^", "shutter_count", "box_contents", "warranty*"),
                "fotoğraf makinesi", "kamera", "canon", "nikon", "lens", "gopro", "objektif", "drone", "dji", "fujifilm",
            ),
        )
        add(
            leaf(
                "electronics", "wearables", "Akıllı Saat ve Bileklik", "Wearables",
                attrs("wearable_brand*", "watch_model^", "color", "battery_health", "box_contents", "warranty*"),
                "akıllı saat", "apple watch", "smartwatch", "bileklik", "galaxy watch", "garmin", "mi band",
            ),
        )
        add(
            leaf(
                "electronics", "smart_home", "Akıllı Ev ve Ağ", "Smart home & networking",
                attrs("smart_home_type!", "model", "warranty"),
                "modem", "router", "mesh", "güvenlik kamerası", "akıllı priz", "akıllı ampul", "tv box", "access point",
            ),
        )
        add(
            leaf(
                "electronics", "accessories", "Aksesuar", "Accessories",
                attrs("accessory_type*", "sealed"),
                "şarj", "kılıf", "powerbank", "kablo", "adaptör", "klavye", "mouse", "usb bellek", "harici disk",
            ),
        )

        add(top("home", "Ev ve Yaşam", "Home & living", "chair"))
        add(
            leaf(
                "home", "furniture", "Mobilya", "Furniture",
                attrs("furniture_type!^", "material*", "color*", "dimensions", "seats", "disassembled"),
                "koltuk", "kanepe", "masa", "sandalye", "dolap", "yatak", "baza", "kitaplık", "sehpa", "gardırop", "berjer", "komodin",
            ),
        )
        add(
            leaf(
                "home", "decor", "Dekorasyon", "Decor", attrs("decor_type*", "color*", "dimensions"),
                "halı", "ayna", "tablo", "vazo", "perde", "dekor", "kilim", "duvar saati",
            ),
        )
        add(
            leaf(
                "home", "kitchen", "Mutfak Gereçleri", "Kitchenware", attrs("kitchen_type*", "home_brand", "sealed"),
                "tencere", "tava", "tabak", "bardak", "çatal", "kahve takımı", "çaydanlık", "yemek takımı", "kek kalıbı",
            ),
        )
        add(
            leaf(
                "home", "lighting", "Aydınlatma", "Lighting", attrs("lighting_type*", "color"),
                "masa lambası", "gece lambası", "lamba", "avize", "abajur", "aplik", "lambader",
            ),
        )
        add(
            leaf(
                "home", "textiles", "Ev Tekstili", "Home textiles", attrs("textile_type*", "bed_size", "sealed"),
                "nevresim", "yorgan", "battaniye", "havlu", "yastık", "pike", "masa örtüsü",
            ),
        )

        add(top("appliances", "Beyaz Eşya ve Ev Aletleri", "Appliances", "kitchen"))
        add(
            leaf(
                "appliances", "large", "Beyaz Eşya", "Large appliances",
                attrs("appliance_type!^", "appliance_brand*^", "energy_class*", "capacity_kg", "built_in*", "usage_period*", "warranty*"),
                "buzdolabı", "çamaşır makinesi", "bulaşık makinesi", "fırın", "ocak", "kurutma", "derin dondurucu", "ankastre", "davlumbaz",
            ),
        )
        add(
            leaf(
                "appliances", "small", "Küçük Ev Aletleri", "Small appliances",
                attrs("small_appliance_type!^", "appliance_brand*^", "usage_period", "box_contents", "warranty*"),
                "süpürge", "blender", "kahve makinesi", "airfryer", "ütü", "tost makinesi", "robot süpürge", "dyson", "mikrodalga", "kettle",
            ),
        )
        add(
            leaf(
                "appliances", "climate", "Isıtma ve Soğutma", "Heating & cooling",
                attrs("climate_type!^", "appliance_brand*", "btu", "energy_class", "usage_period", "warranty"),
                "klima", "vantilatör", "ısıtıcı", "soba", "nem alma", "hava temizleyici",
            ),
        )

        add(top("fashion", "Moda", "Fashion", "apparel"))
        add(
            leaf(
                "fashion", "women", "Kadın Giyim", "Women's clothing",
                attrs("women_clothing_type!", "clothing_size!^", "fashion_brand*^", "color*", "fabric", "tags_on*"),
                "elbise", "bluz", "etek", "kadın", "tunik", "kaban", "trençkot", "abiye", "tesettür",
            ),
        )
        add(
            leaf(
                "fashion", "men", "Erkek Giyim", "Men's clothing",
                attrs("men_clothing_type!", "clothing_size!^", "fashion_brand*^", "color*", "fabric", "tags_on*"),
                "gömlek", "erkek", "takım elbise", "mont", "sweatshirt", "kazak", "polo",
            ),
        )
        add(
            leaf(
                "fashion", "shoes", "Ayakkabı", "Shoes",
                attrs("shoe_size!^", "gender*", "shoe_type*", "fashion_brand*^", "color*", "tags_on"),
                "ayakkabı", "sneaker", "bot", "çizme", "topuklu", "terlik", "nike", "adidas", "babet",
            ),
        )
        add(
            leaf(
                "fashion", "bags", "Çanta ve Cüzdan", "Bags",
                attrs("bag_type!", "fashion_brand*^", "color*", "gender", "has_receipt"),
                "çanta", "cüzdan", "sırt çantası", "valiz", "el çantası", "portföy",
            ),
        )
        add(
            leaf(
                "fashion", "watches_jewelry", "Saat ve Takı", "Watches & jewelry",
                attrs("jewelry_type!", "fashion_brand*^", "jewelry_material*", "gender*", "has_receipt"),
                "saat", "kolye", "küpe", "bileklik", "yüzük", "takı", "kol saati",
            ),
        )
        add(
            leaf(
                "fashion", "accessories", "Moda Aksesuarı", "Fashion accessories",
                attrs("fashion_accessory_type*", "fashion_brand^", "gender", "color"),
                "güneş gözlüğü", "şapka", "bere", "kemer", "şal", "atkı", "kravat",
            ),
        )

        add(top("kids", "Anne, Bebek ve Çocuk", "Baby & kids", "child"))
        add(
            leaf(
                "kids", "strollers", "Bebek Arabası ve Oto Koltuğu", "Strollers & car seats",
                attrs("stroller_type!", "kids_brand*^", "color"),
                "bebek arabası", "puset", "oto koltuğu", "ana kucağı", "travel sistem", "kanguru",
            ),
        )
        add(
            leaf(
                "kids", "clothing", "Çocuk Giyim", "Kids' clothing", attrs("kids_age!^", "gender*", "fashion_brand", "color", "tags_on"),
                "bebek kıyafeti", "çocuk mont", "zıbın", "tulum", "çocuk ayakkabı",
            ),
        )
        add(
            leaf(
                "kids", "room", "Bebek ve Çocuk Odası", "Nursery", attrs("nursery_type*", "kids_brand", "color"),
                "beşik", "park yatak", "mama sandalyesi", "çocuk odası", "karyola",
            ),
        )
        add(
            leaf(
                "kids", "toys", "Oyuncak", "Toys", attrs("toy_type*", "kids_age*^", "kids_brand", "complete"),
                "oyuncak", "lego", "puzzle", "bebek", "oyun halısı", "akülü araba", "peluş",
            ),
        )
        add(
            leaf(
                "kids", "care", "Beslenme ve Bakım", "Feeding & care", attrs("care_type*", "kids_brand", "sealed"),
                "biberon", "göğüs pompası", "mama", "emzik", "sterilizatör", "bebek telsizi",
            ),
        )

        add(top("sports", "Spor ve Outdoor", "Sports & outdoors", "sports"))
        add(
            leaf(
                "sports", "bikes", "Bisiklet ve Scooter", "Bikes & scooters",
                attrs("bike_type!", "wheel_size*^", "frame_size*", "gears", "brake_type*", "bike_brand*", "electric*", "range_km"),
                "bisiklet", "scooter", "jant", "kadro", "elektrikli scooter", "bmx",
            ),
        )
        add(
            leaf(
                "sports", "fitness", "Fitness", "Fitness", attrs("fitness_type*", "usage_period"),
                "dambıl", "koşu bandı", "kondisyon bisikleti", "ağırlık", "yoga matı", "fitness",
            ),
        )
        add(
            leaf(
                "sports", "camping", "Kamp ve Outdoor", "Camping", attrs("camping_type*", "capacity_people"),
                "çadır", "uyku tulumu", "kamp", "trekking", "kamp sandalyesi",
            ),
        )
        add(
            leaf(
                "sports", "team_racket", "Takım ve Raket Sporları", "Team & racket sports", attrs("sport_type*"),
                "top", "raket", "forma", "tenis", "basketbol", "krampon",
            ),
        )
        add(
            leaf(
                "sports", "winter_water", "Kış ve Su Sporları", "Winter & water sports", attrs("winter_water_type*"),
                "kayak", "snowboard", "sörf", "dalış", "paten", "sup",
            ),
        )
        add(
            leaf(
                "sports", "fishing", "Balıkçılık", "Fishing", attrs("fishing_type*"),
                "olta", "kamış", "balık", "makine", "suni yem",
            ),
        )

        add(top("hobby", "Hobi, Kitap ve Müzik", "Hobbies, books & music", "book"))
        add(
            leaf(
                "hobby", "books", "Kitap ve Dergi", "Books & magazines", attrs("book_genre*^", "author", "language*"),
                "kitap", "roman", "dergi", "ansiklopedi", "test kitabı",
            ),
        )
        add(
            leaf(
                "hobby", "instruments", "Müzik Aletleri", "Musical instruments",
                attrs("instrument_type!", "instrument_brand*^", "has_case"),
                "gitar", "piyano", "keman", "bağlama", "saz", "davul", "org", "ukulele", "ud",
            ),
        )
        add(leaf("hobby", "media", "Plak, CD ve Film", "Records, CDs & films", attrs("media_type*"), "plak", "cd", "dvd", "pikap", "kaset"))
        add(
            leaf(
                "hobby", "collectibles", "Koleksiyon ve Antika", "Collectibles & antiques", attrs("collectible_type*"),
                "antika", "koleksiyon", "pul", "madeni para", "figür",
            ),
        )
        add(
            leaf(
                "hobby", "crafts", "El Sanatları ve Hobi", "Crafts", attrs("craft_type*"),
                "boya", "tuval", "örgü", "dikiş makinesi", "maket",
            ),
        )
        add(
            leaf(
                "hobby", "board_games", "Kutu Oyunları ve Puzzle", "Board games & puzzles", attrs("game_type*", "complete"),
                "kutu oyunu", "puzzle", "yapboz", "satranç", "tavla", "okey", "monopoly", "catan",
            ),
        )

        add(top("diy", "Yapı Market ve Bahçe", "DIY & garden", "handyman"))
        add(
            leaf(
                "diy", "tools", "El ve Elektrikli Aletler", "Tools",
                attrs("tool_type!^", "power_source*", "tool_brand*^", "voltage"),
                "matkap", "vidalama", "spiral", "testere", "alet çantası", "bosch", "makita", "kompresör",
            ),
        )
        add(
            leaf(
                "diy", "garden", "Bahçe", "Garden", attrs("garden_type*", "power_source"),
                "çim biçme", "bahçe", "hortum", "saksı", "mangal", "tırpan",
            ),
        )
        add(
            leaf(
                "diy", "materials", "Yapı Malzemesi", "Building materials", attrs("building_material_type*"),
                "fayans", "parke", "boya", "kapı", "pencere", "musluk", "seramik",
            ),
        )

        add(top("pets", "Evcil Hayvan Ürünleri", "Pet supplies", "pets"))
        add(
            leaf(
                "pets", "supplies", "Kafes, Taşıma ve Aksesuar", "Supplies", attrs("pet_type!", "pet_supply_type*^", "pet_size"),
                "kafes", "taşıma çantası", "kedi", "köpek", "tasma", "kum kabı", "tırmalama",
            ),
        )
        add(leaf("pets", "aquarium", "Akvaryum", "Aquariums", attrs("capacity_l*^", "dimensions"), "akvaryum", "filtre"))
        add(leaf("pets", "care", "Mama ve Bakım", "Food & care", attrs("pet_type!", "sealed!"), "kedi maması", "köpek maması", "ödül maması"))

        add(top("beauty", "Kişisel Bakım ve Güzellik", "Beauty & personal care", "spa"))
        add(
            leaf(
                "beauty", "devices", "Saç ve Cilt Bakım Aletleri", "Hair & skin devices",
                attrs("beauty_device_type!^", "appliance_brand*", "usage_period", "warranty"),
                "saç kurutma", "düzleştirici", "epilatör", "tıraş makinesi", "maşa", "ipl",
            ),
        )
        add(
            leaf(
                "beauty", "fragrance", "Parfüm", "Fragrance",
                attrs("fragrance_brand*^", "gender*", "volume_ml^", "remaining_percent", "sealed*", "has_receipt"),
                "parfüm", "edp", "edt", "kolonya",
            ),
        )
        add(
            leaf(
                "beauty", "cosmetics", "Kozmetik", "Cosmetics", attrs("cosmetics_type*", "sealed!", "expiry"),
                "makyaj", "ruj", "fondöten", "krem", "kozmetik", "serum",
            ),
        )

        add(top("auto_parts", "Oto Aksesuar ve Yedek Parça", "Car parts & accessories", "car_repair"))
        add(
            leaf(
                "auto_parts", "tires", "Lastik ve Jant", "Tires & wheels",
                attrs("tire_size!^", "tire_season*^", "tire_brand*", "tire_count", "production_year", "tread_mm", "with_rims*"),
                "lastik", "jant", "kış lastiği", "yaz lastiği",
            ),
        )
        add(
            leaf(
                "auto_parts", "electronics", "Oto Ses ve Multimedya", "Car audio", attrs("car_electronics_type*", "compatible_with"),
                "teyp", "navigasyon", "araç kamerası", "oto hoparlör", "carplay",
            ),
        )
        add(
            leaf(
                "auto_parts", "accessories", "İç ve Dış Aksesuar", "Accessories", attrs("compatible_with"),
                "paspas", "koltuk kılıfı", "port bagaj", "far", "ayna", "yedek parça",
            ),
        )
        add(
            leaf(
                "auto_parts", "moto_gear", "Motosiklet Ekipmanı", "Motorcycle gear",
                attrs("moto_gear_type!", "clothing_size", "fashion_brand"),
                "kask", "motosiklet montu", "motor eldiveni", "interkom",
            ),
        )

        add(top("office", "İş ve Ofis", "Office & business", "work"))
        add(
            leaf(
                "office", "furniture", "Ofis Mobilyası", "Office furniture", attrs("office_furniture_type*", "color"),
                "ofis koltuğu", "çalışma masası", "dosya dolabı", "toplantı masası", "oyuncu koltuğu",
            ),
        )
        add(
            leaf(
                "office", "devices", "Yazıcı ve Ofis Elektroniği", "Printers & office devices",
                attrs("office_device_type!", "model", "warranty"),
                "yazıcı", "tarayıcı", "toner", "kartuş", "lazer yazıcı",
            ),
        )
        add(leaf("office", "stationery", "Kırtasiye", "Stationery", attrs("sealed"), "kırtasiye", "defter", "kalem", "ajanda"))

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
