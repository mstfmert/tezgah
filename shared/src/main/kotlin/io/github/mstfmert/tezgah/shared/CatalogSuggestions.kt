package io.github.mstfmert.tezgah.shared

/**
 * Popular brands and models offered as one-tap suggestions while listing. They only speed up typing:
 * the fields accept any text, so an older or newer model is never blocked. The server serves these
 * with the catalog, so the lists can be refreshed without an app update.
 */
internal object CatalogSuggestions {
    val phoneModels: Map<String, List<String>> = mapOf(
        "apple" to listOf(
            "iPhone 17 Pro Max", "iPhone 17 Pro", "iPhone Air", "iPhone 17", "iPhone 16e",
            "iPhone 16 Pro Max", "iPhone 16 Pro", "iPhone 16 Plus", "iPhone 16",
            "iPhone 15 Pro Max", "iPhone 15 Pro", "iPhone 15 Plus", "iPhone 15",
            "iPhone 14 Pro Max", "iPhone 14 Pro", "iPhone 14 Plus", "iPhone 14",
            "iPhone 13 Pro Max", "iPhone 13 Pro", "iPhone 13", "iPhone 13 mini",
            "iPhone 12 Pro Max", "iPhone 12 Pro", "iPhone 12", "iPhone 12 mini",
            "iPhone 11 Pro Max", "iPhone 11 Pro", "iPhone 11", "iPhone SE (2022)", "iPhone SE (2020)", "iPhone XR",
        ),
        "samsung" to listOf(
            "Galaxy S26 Ultra", "Galaxy S26+", "Galaxy S26",
            "Galaxy S25 Ultra", "Galaxy S25+", "Galaxy S25", "Galaxy S25 Edge", "Galaxy S25 FE",
            "Galaxy S24 Ultra", "Galaxy S24+", "Galaxy S24", "Galaxy S24 FE",
            "Galaxy S23 Ultra", "Galaxy S23", "Galaxy S23 FE", "Galaxy S22 Ultra", "Galaxy S22",
            "Galaxy Z Fold7", "Galaxy Z Flip7", "Galaxy Z Fold6", "Galaxy Z Flip6", "Galaxy Z Flip5",
            "Galaxy A56", "Galaxy A55", "Galaxy A36", "Galaxy A35", "Galaxy A26", "Galaxy A25", "Galaxy A16", "Galaxy A15",
            "Galaxy A54", "Galaxy A34",
        ),
        "xiaomi" to listOf(
            "Xiaomi 15 Ultra", "Xiaomi 15T Pro", "Xiaomi 15T", "Xiaomi 15", "Xiaomi 14T Pro", "Xiaomi 14T", "Xiaomi 14",
            "Xiaomi 13T", "Redmi Note 14 Pro+", "Redmi Note 14 Pro", "Redmi Note 14", "Redmi Note 13 Pro", "Redmi Note 13",
            "Redmi 14C", "Redmi 13", "Poco F7 Pro", "Poco F7", "Poco X7 Pro", "Poco X7", "Poco F6", "Poco X6 Pro",
        ),
        "huawei" to listOf("Pura 80 Pro", "Pura 70 Pro", "Mate X6", "nova 13", "nova 12", "P60 Pro", "P30 Pro", "nova 11"),
        "oppo" to listOf("Find X8 Pro", "Find X8", "Reno14 Pro", "Reno14", "Reno13 Pro", "Reno13", "Reno12", "A80", "A60", "A79"),
        "realme" to listOf("GT 7 Pro", "GT 7", "14 Pro+", "14 Pro", "13 Pro+", "13", "C75", "C67", "C61", "Note 60"),
        "google" to listOf(
            "Pixel 10 Pro XL", "Pixel 10 Pro", "Pixel 10", "Pixel 9a", "Pixel 9 Pro XL", "Pixel 9 Pro", "Pixel 9",
            "Pixel 8 Pro", "Pixel 8", "Pixel 8a", "Pixel 7 Pro", "Pixel 7", "Pixel 7a",
        ),
        "honor" to listOf("Magic7 Pro", "Magic7 Lite", "Honor 400 Pro", "Honor 400", "Honor 200 Pro", "Honor 200", "X9c", "X8b", "Honor 90"),
    )

    val tabletModels: Map<String, List<String>> = mapOf(
        "apple" to listOf(
            "iPad Pro (M5)", "iPad Pro (M4)", "iPad Air (M3)", "iPad Air (M2)", "iPad (A16)", "iPad 10. nesil",
            "iPad 9. nesil", "iPad mini (A17 Pro)", "iPad mini 6",
        ),
        "samsung" to listOf(
            "Galaxy Tab S11 Ultra", "Galaxy Tab S11", "Galaxy Tab S10 Ultra", "Galaxy Tab S10+", "Galaxy Tab S10 FE",
            "Galaxy Tab S9", "Galaxy Tab S9 FE", "Galaxy Tab A9+", "Galaxy Tab A9",
        ),
        "lenovo" to listOf("Tab P12", "Tab M11", "Tab M10", "Legion Tab", "Yoga Tab"),
        "xiaomi" to listOf("Pad 7 Pro", "Pad 7", "Pad 6", "Redmi Pad 2", "Redmi Pad Pro", "Redmi Pad SE"),
        "huawei" to listOf("MatePad Pro", "MatePad 11.5", "MatePad SE"),
    )

    val watchModels: Map<String, List<String>> = mapOf(
        "apple" to listOf(
            "Apple Watch Series 11",
            "Apple Watch Series 10",
            "Apple Watch Series 9",
            "Apple Watch Series 8",
            "Apple Watch Ultra 3",
            "Apple Watch Ultra 2",
            "Apple Watch Ultra",
            "Apple Watch SE",
        ),
        "samsung" to listOf(
            "Galaxy Watch8 Classic", "Galaxy Watch8", "Galaxy Watch Ultra", "Galaxy Watch7", "Galaxy Watch6 Classic",
            "Galaxy Watch6", "Galaxy Watch5 Pro", "Galaxy Watch5", "Galaxy Fit3",
        ),
        "huawei" to listOf("Watch GT 5 Pro", "Watch GT 5", "Watch GT 4", "Watch Fit 4", "Watch Fit 3", "Band 10", "Band 9"),
        "xiaomi" to listOf("Watch S4", "Watch S3", "Smart Band 10", "Smart Band 9", "Redmi Watch 5"),
        "garmin" to listOf("Fenix 8", "Forerunner 965", "Forerunner 265", "Venu 3", "Instinct 3", "Vivoactive 5"),
        "amazfit" to listOf("Balance", "GTR 4", "T-Rex 3", "Active 2"),
    )

    val consoleModels: Map<String, List<String>> = mapOf(
        "playstation" to listOf("PS5 Pro", "PS5 Slim", "PS5", "PS4 Pro", "PS4 Slim", "PS4", "PlayStation Portal", "PS VR2"),
        "xbox" to listOf("Xbox Series X", "Xbox Series S", "Xbox One X", "Xbox One S"),
        "nintendo" to listOf("Switch 2", "Switch OLED", "Switch", "Switch Lite"),
        "pc" to listOf("Steam Deck OLED", "Steam Deck", "ROG Ally X", "ROG Ally", "Legion Go"),
    )

    val gpus = listOf(
        "RTX 5090", "RTX 5080", "RTX 5070 Ti", "RTX 5070", "RTX 5060 Ti", "RTX 5060",
        "RTX 4090", "RTX 4080 Super", "RTX 4070 Ti Super", "RTX 4070 Super", "RTX 4070", "RTX 4060 Ti", "RTX 4060",
        "RTX 3080", "RTX 3070", "RTX 3060 Ti", "RTX 3060", "RTX 3050", "GTX 1660 Super", "GTX 1650",
        "RX 9070 XT", "RX 9070", "RX 7900 XTX", "RX 7800 XT", "RX 7700 XT", "RX 7600", "RX 6700 XT", "RX 6600",
        "Arc B580", "Dahili grafik",
    )

    val fashionBrands = listOf(
        "Zara", "Mango", "H&M", "LC Waikiki", "Koton", "Mavi", "DeFacto", "Bershka", "Pull&Bear", "Stradivarius",
        "Massimo Dutti", "Network", "Vakko", "Beymen", "İpekyol", "Twist", "Nike", "Adidas", "Puma", "New Balance",
        "Converse", "Levi's", "Tommy Hilfiger", "Lacoste", "Michael Kors", "Guess",
    )

    val fragranceBrands = listOf(
        "Chanel", "Dior", "Yves Saint Laurent", "Giorgio Armani", "Tom Ford", "Versace", "Lancôme", "Paco Rabanne",
        "Hugo Boss", "Jo Malone", "Montblanc", "Calvin Klein",
    )

    val kidsBrands = listOf(
        "Chicco", "Joie", "Cybex", "Kraft", "Baby2Go", "Maxi-Cosi", "Bugaboo", "Prego", "Kinderkraft", "Graco",
        "Britax Römer", "LEGO", "Fisher-Price", "Philips Avent",
    )

    val bikeBrands = listOf(
        "Bianchi", "Salcano", "Kron", "Trek", "Giant", "Cannondale", "Scott", "Carraro", "Corelli", "Specialized",
        "Xiaomi", "Segway-Ninebot",
    )

    val toolBrands = listOf("Bosch", "Makita", "DeWalt", "Black+Decker", "Metabo", "Milwaukee", "Einhell", "Ryobi", "Stanley", "Hilti", "Ingco")

    val instrumentBrands = listOf("Yamaha", "Fender", "Gibson", "Ibanez", "Epiphone", "Cort", "Casio", "Roland", "Korg", "Kawai", "Valler")

    val tireBrands = listOf("Michelin", "Bridgestone", "Continental", "Pirelli", "Goodyear", "Lassa", "Petlas", "Hankook", "Kumho", "Falken")

    val kitchenBrands = listOf("Karaca", "Emsan", "Paşabahçe", "Korkmaz", "Tefal", "Jumbo", "Bernardo", "Schafer", "Hisar")
}
