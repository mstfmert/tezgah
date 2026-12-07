package io.github.mstfmert.tezgah.shared

/** Search and filter options for the listing feed. All fields are optional. */
data class ListingQuery(
    val text: String = "",
    /** Any category id; a parent category includes everything under it. */
    val categoryId: String? = null,
    val city: String = "",
    val district: String = "",
    val minPriceKurus: Long? = null,
    val maxPriceKurus: Long? = null,
    val sort: SortOrder = SortOrder.NEWEST,
    /** Exact attribute filters, e.g. phone_brand=apple. Only a category's filterable attributes apply. */
    val attributes: Map<String, String> = emptyMap(),
) {
    /** Stable key for caching one result set per distinct query. */
    val cacheKey: String
        get() = listOf(
            TurkishText.fold(text),
            categoryId.orEmpty(),
            TurkishText.fold(city),
            TurkishText.fold(district),
            minPriceKurus?.toString().orEmpty(),
            maxPriceKurus?.toString().orEmpty(),
            sort.name,
            attributes.toSortedMap().entries.joinToString(",") { "${it.key}=${it.value}" },
        ).joinToString("|")

    val isDefault: Boolean get() = this == ListingQuery()

    fun toParameters(): Map<String, String> = buildMap {
        if (text.isNotBlank()) put("q", text.trim())
        categoryId?.let { put("category", it) }
        if (city.isNotBlank()) put("city", city.trim())
        if (district.isNotBlank()) put("district", district.trim())
        minPriceKurus?.let { put("minPrice", it.toString()) }
        maxPriceKurus?.let { put("maxPrice", it.toString()) }
        put("sort", sort.name)
        for ((key, value) in attributes) if (value.isNotBlank()) put("$ATTRIBUTE_PREFIX$key", value)
    }
}

/** Query parameter prefix for attribute filters: `a.storage_gb=128 GB`. */
const val ATTRIBUTE_PREFIX = "a."

/**
 * Reads a query back from [ListingQuery.toParameters]. Lenient: a value that doesn't parse is left
 * out, so a saved search from an older app version still opens.
 */
fun listingQueryOf(parameters: Map<String, String>): ListingQuery = ListingQuery(
    text = parameters["q"].orEmpty(),
    categoryId = parameters["category"]?.takeIf { it.isNotBlank() },
    city = parameters["city"].orEmpty(),
    district = parameters["district"].orEmpty(),
    minPriceKurus = parameters["minPrice"]?.toLongOrNull(),
    maxPriceKurus = parameters["maxPrice"]?.toLongOrNull(),
    sort = SortOrder.entries.firstOrNull { it.name == parameters["sort"] } ?: SortOrder.NEWEST,
    attributes = parameters.filterKeys { it.startsWith(ATTRIBUTE_PREFIX) }.mapKeys { it.key.removePrefix(ATTRIBUTE_PREFIX) },
)
