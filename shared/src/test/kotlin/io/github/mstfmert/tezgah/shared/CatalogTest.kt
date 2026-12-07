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
    fun twelveActiveDepartmentsAndRegulatedOnesWaitForVerification() {
        assertThat(catalog.topLevel().map { it.id }).containsExactly(
            "electronics", "home", "appliances", "fashion", "kids", "sports", "hobby", "diy", "pets", "beauty", "auto_parts", "other",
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
}
