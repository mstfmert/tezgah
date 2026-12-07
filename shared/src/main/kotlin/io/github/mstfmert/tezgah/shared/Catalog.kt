package io.github.mstfmert.tezgah.shared

import kotlinx.serialization.Serializable

// The category tree and the attributes each category asks for. The server serves this catalog
// (GET /api/v1/catalog) and clients cache it, so new categories or fields need no app update. A copy
// is bundled in the app for the very first launch and for offline use.

@Serializable
enum class AttributeType { TEXT, NUMBER, SELECT, BOOLEAN }

/** Where an attribute is shown on the listing page: what it is, its technical specs, or its condition. */
@Serializable
enum class AttributeGroup { GENERAL, SPECS, CONDITION }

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
    val group: AttributeGroup = AttributeGroup.SPECS,
    /** Values offered as one-tap chips for a TEXT field (popular brands, models). Any text is still accepted. */
    val suggestions: List<String> = emptyList(),
    /** When set, the suggestions depend on the value chosen for this other attribute (models by brand). */
    val suggestionsFrom: String? = null,
    val suggestionsByValue: Map<String, List<String>> = emptyMap(),
) {
    /** Suggestions for the values entered so far: by the parent attribute when it is set, else the general list. */
    fun suggestionsFor(values: Map<String, String>): List<String> {
        val parent = suggestionsFrom?.let { values[it] }
        return parent?.let { suggestionsByValue[it] } ?: suggestions
    }

    fun option(value: String): OptionDto? = options.firstOrNull { it.value == value }
}

@Serializable
data class CategoryAttributeDto(
    val key: String,
    val required: Boolean = false,
    val filterable: Boolean = false,
    /** Shown on listing cards as a short spec line, e.g. "256 GB · 8 GB RAM". */
    val highlight: Boolean = false,
)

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

    /** Attributes a search in this category (or department) can filter by, in catalog order, without duplicates. */
    fun filterableAttributes(categoryId: String): List<AttributeDto> =
        subtreeIds(categoryId).asSequence()
            .mapNotNull { category(it) }
            .sortedBy { it.sortOrder }
            .flatMap { c -> c.attributes.asSequence().filter { it.filterable } }
            .mapNotNull { attribute(it.key) }
            .distinctBy { it.key }
            .toList()

    /**
     * The short spec line for a listing card, from the category's highlighted attributes: "iPhone 15 · 128 GB".
     * Booleans are left out; numbers carry their unit.
     */
    fun highlights(categoryId: String, values: Map<String, String>, turkish: Boolean): List<String> {
        val category = category(categoryId) ?: return emptyList()
        return category.attributes.filter { it.highlight }.mapNotNull { ref ->
            val value = values[ref.key]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val definition = attribute(ref.key) ?: return@mapNotNull null
            definition.display(value, turkish)?.let { text ->
                when {
                    // "8 GB" alone is ambiguous next to storage, so RAM says what it is.
                    ref.key == "ram_gb" -> "$text RAM"

                    // A bare "M" or "42" means nothing on a card: name it ("Beden M").
                    text.length <= 3 -> "${if (turkish) definition.labelTr else definition.labelEn} $text"

                    else -> text
                }
            }
        }
    }
}

/** A value as people read it: the option's label, a number with its unit, or null for a boolean. */
fun AttributeDto.display(value: String, turkish: Boolean): String? = when (type) {
    AttributeType.SELECT -> option(value)?.let { if (turkish) it.tr else it.en } ?: value

    AttributeType.BOOLEAN -> null

    AttributeType.NUMBER -> when (unit) {
        null -> value
        "%" -> if (turkish) "%$value" else "$value%"
        else -> "$value $unit"
    }

    AttributeType.TEXT -> value
}

/**
 * Attribute filters in a search. A SELECT, BOOLEAN or TEXT filter matches any of its values
 * (`a.storage_gb=128 GB|256 GB`); a NUMBER filter is a range with either end open (`a.screen_inch=40..65`).
 */
sealed interface AttributeFilter {
    data class AnyOf(val values: List<String>) : AttributeFilter
    data class Range(val min: Long?, val max: Long?) : AttributeFilter

    companion object {
        const val SEPARATOR = "|"
        const val RANGE = ".."
        const val MAX_VALUES = 10

        fun anyOf(values: Collection<String>): String = values.filter { it.isNotBlank() }.joinToString(SEPARATOR)
        fun range(min: Long?, max: Long?): String = if (min == null && max == null) "" else "${min ?: ""}$RANGE${max ?: ""}"

        /** Reads a raw filter for this attribute, or null when it is empty or malformed. */
        fun parse(definition: AttributeDto, raw: String): AttributeFilter? {
            val text = raw.trim()
            if (text.isEmpty() || text.length > 200) return null
            return if (definition.type == AttributeType.NUMBER) {
                val parts = text.split(RANGE)
                when (parts.size) {
                    1 -> parts[0].toLongOrNull()?.let { Range(it, it) }

                    2 -> {
                        val min = parts[0].takeIf { it.isNotBlank() }?.let { it.toLongOrNull() ?: return null }
                        val max = parts[1].takeIf { it.isNotBlank() }?.let { it.toLongOrNull() ?: return null }
                        if (min == null && max == null) null else Range(min, max)
                    }

                    else -> null
                }
            } else {
                val values = text.split(SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_VALUES)
                values.takeIf { it.isNotEmpty() }?.let { AnyOf(it) }
            }
        }
    }
}
