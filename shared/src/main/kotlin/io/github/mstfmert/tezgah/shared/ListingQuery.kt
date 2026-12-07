package io.github.mstfmert.tezgah.shared

/** Search and filter options for the listing feed. All fields are optional. */
data class ListingQuery(
    val text: String = "",
    val category: Category? = null,
    val city: String = "",
    val minPriceKurus: Long? = null,
    val maxPriceKurus: Long? = null,
    val sort: SortOrder = SortOrder.NEWEST,
) {
    /** Stable key for caching one result set per distinct query. */
    val cacheKey: String
        get() = listOf(
            text.trim().lowercase(),
            category?.name.orEmpty(),
            city.trim().lowercase(),
            minPriceKurus?.toString().orEmpty(),
            maxPriceKurus?.toString().orEmpty(),
            sort.name,
        ).joinToString("|")

    val isDefault: Boolean get() = this == ListingQuery()

    fun toParameters(): Map<String, String> = buildMap {
        if (text.isNotBlank()) put("q", text.trim())
        category?.let { put("category", it.name) }
        if (city.isNotBlank()) put("city", city.trim())
        minPriceKurus?.let { put("minPrice", it.toString()) }
        maxPriceKurus?.let { put("maxPrice", it.toString()) }
        put("sort", sort.name)
    }
}
