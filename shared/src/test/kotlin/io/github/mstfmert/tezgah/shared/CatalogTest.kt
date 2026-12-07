package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class CatalogTest {
    private val catalog = DefaultCatalog.catalog

    @Test
    fun idsAreUniqueAndParentsExist() {
        val ids = catalog.categories.map { it.id }
        assertThat(ids).containsNoDuplicates()
        for (category in catalog.categories) {
            category.parentId?.let { assertThat(catalog.category(it)).isNotNull() }
        }
    }

    @Test
    fun everyReferencedAttributeIsDefined() {
        assertThat(catalog.attributes.map { it.key }).containsNoDuplicates()
        for (category in catalog.categories) {
            for (attribute in category.attributes) {
                assertWithMessage("${category.id} → ${attribute.key}").that(catalog.attribute(attribute.key)).isNotNull()
            }
        }
        for (attribute in catalog.attributes.filter { it.type == AttributeType.SELECT }) {
            assertThat(attribute.options).isNotEmpty()
            assertThat(attribute.options.map { it.value }).containsNoDuplicates()
        }
    }

    @Test
    fun thirteenActiveDepartmentsAndRegulatedOnesWaitForVerification() {
        assertThat(catalog.topLevel().map { it.id }).containsExactly(
            "electronics", "home", "appliances", "fashion", "kids", "sports", "hobby", "diy", "pets", "beauty", "auto_parts", "office", "other",
        ).inOrder()
        val regulated = catalog.categories.filter { it.regulated }
        assertThat(regulated.map { it.id }).containsExactly("vehicles", "vehicles.cars", "real_estate", "real_estate.housing")
        assertThat(regulated.all { it.requiresVerification && !it.isActive }).isTrue()
        assertThat(catalog.postableLeaves().none { it.regulated }).isTrue()
    }

    @Test
    fun subtreeIncludesChildren() {
        val ids = catalog.subtreeIds("electronics")
        assertThat(ids).contains("electronics")
        assertThat(ids).contains("electronics.phones")
        assertThat(ids).doesNotContain("home.furniture")
        assertThat(catalog.isLeaf("electronics")).isFalse()
        assertThat(catalog.isLeaf("electronics.phones")).isTrue()
    }

    @Test
    fun catalogSurvivesAJsonRoundTrip() {
        val json = TezgahJson.encodeToString(CatalogDto.serializer(), catalog)
        val decoded = TezgahJson.decodeFromString(CatalogDto.serializer(), json)
        assertThat(decoded).isEqualTo(catalog)
        assertThat(decoded.postableLeaves()).isEqualTo(catalog.postableLeaves())
    }

    @Test
    fun suggestionsAndHighlightsReferToRealAttributes() {
        for (attribute in catalog.attributes) {
            attribute.suggestionsFrom?.let { parent ->
                val definition = catalog.attribute(parent)
                assertWithMessage("${attribute.key} → $parent").that(definition).isNotNull()
                // Every brand that has model suggestions is one of the brand options.
                assertThat(definition!!.options.map { it.value }).containsAtLeastElementsIn(attribute.suggestionsByValue.keys)
            }
        }
        for (category in catalog.postableLeaves()) {
            assertWithMessage("${category.id} has too many card highlights")
                .that(category.attributes.count { it.highlight }).isAtMost(3)
        }
    }

    @Test
    fun phonesAskForRamAndConditionAndSuggestModelsByBrand() {
        val phones = catalog.category("electronics.phones")!!
        val keys = phones.attributes.map { it.key }
        assertThat(keys).containsAtLeast("phone_brand", "model", "storage_gb", "ram_gb", "battery_health", "screen_condition")
        val model = catalog.attribute("model")!!
        assertThat(model.suggestionsFor(mapOf("phone_brand" to "apple"))).contains("iPhone 15 Pro")
        assertThat(model.suggestionsFor(mapOf("phone_brand" to "samsung"))).contains("Galaxy S24")
        assertThat(model.suggestionsFor(emptyMap())).isEmpty()
    }

    @Test
    fun cardHighlightsReadLikeASpecLine() {
        val values = mapOf("phone_brand" to "apple", "model" to "iPhone 13", "storage_gb" to "128 GB", "ram_gb" to "4 GB", "warranty" to "true")
        assertThat(catalog.highlights("electronics.phones", values, turkish = true)).containsExactly("iPhone 13", "128 GB", "4 GB RAM").inOrder()
        assertThat(catalog.highlights("beauty.fragrance", mapOf("fragrance_brand" to "Dior", "volume_ml" to "100"), turkish = true))
            .containsExactly("Dior", "100 ml").inOrder()
        // A bare size is named, so "42" on a card reads as a shoe size.
        assertThat(catalog.highlights(shoes(), mapOf("shoe_size" to "42"), turkish = true)).containsExactly("Numara 42")
    }

    private fun shoes() = catalog.categories.first { cat -> cat.attributes.any { it.key == "shoe_size" } }.id

    @Test
    fun departmentFiltersCollectTheirLeaves() {
        val keys = catalog.filterableAttributes("electronics").map { it.key }
        assertThat(keys).containsAtLeast("phone_brand", "storage_gb", "ram_gb", "screen_inch")
        assertThat(keys).containsNoDuplicates()
        assertThat(catalog.filterableAttributes("electronics.phones").map { it.key }).doesNotContain("screen_inch")
    }

    @Test
    fun filtersParseMultipleValuesAndRanges() {
        val storage = catalog.attribute("storage_gb")!!
        assertThat(AttributeFilter.parse(storage, "128 GB|256 GB")).isEqualTo(AttributeFilter.AnyOf(listOf("128 GB", "256 GB")))
        val screen = catalog.attribute("screen_inch")!!
        assertThat(AttributeFilter.parse(screen, "40..65")).isEqualTo(AttributeFilter.Range(40, 65))
        assertThat(AttributeFilter.parse(screen, "..55")).isEqualTo(AttributeFilter.Range(null, 55))
        assertThat(AttributeFilter.parse(screen, "50")).isEqualTo(AttributeFilter.Range(50, 50))
        assertThat(AttributeFilter.parse(screen, "abc..")).isNull()
        assertThat(AttributeFilter.parse(screen, "..")).isNull()
        assertThat(AttributeFilter.range(40, null)).isEqualTo("40..")
    }
}
