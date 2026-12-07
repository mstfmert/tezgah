package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.FieldError.Rule
import org.junit.Test

class RulesTest {
    private val catalog = DefaultCatalog.catalog
    private val valid = CreateListingRequest(
        title = "Bisiklet 26 jant",
        description = "Az kullanılmış, bakımlı.",
        priceKurus = 3_500_00,
        categoryId = "sports.bikes",
        condition = ItemCondition.GOOD,
        city = "İstanbul",
        attributes = mapOf("bike_type" to "mountain", "wheel_size" to "26\""),
    )

    @Test
    fun validListingHasNoErrors() {
        assertThat(Rules.validate(valid, catalog)).isEmpty()
    }

    @Test
    fun titleIsTrimmedBeforeLengthCheck() {
        assertThat(Rules.validate(valid.copy(title = "   abc   "), catalog))
            .containsExactly(FieldError("title", Rule.TOO_SHORT))
    }

    @Test
    fun blankFieldsAreRequired() {
        val errors = Rules.validate(valid.copy(title = " ", description = "", city = ""), catalog)
        assertThat(errors.map { it.field to it.rule }).containsExactly(
            "title" to Rule.REQUIRED,
            "description" to Rule.REQUIRED,
            "city" to Rule.REQUIRED,
        )
    }

    @Test
    fun priceMustBeInRange() {
        assertThat(Rules.validate(valid.copy(priceKurus = -1), catalog)).containsExactly(FieldError("price", Rule.OUT_OF_RANGE))
        assertThat(Rules.validate(valid.copy(priceKurus = Rules.PRICE_MAX_KURUS + 1), catalog))
            .containsExactly(FieldError("price", Rule.OUT_OF_RANGE))
        assertThat(Rules.validate(valid.copy(priceKurus = 0), catalog)).isEmpty()
    }

    @Test
    fun descriptionTooLong() {
        val errors = Rules.validate(valid.copy(description = "x".repeat(Rules.DESCRIPTION_MAX + 1)), catalog)
        assertThat(errors).containsExactly(FieldError("description", Rule.TOO_LONG))
    }

    @Test
    fun categoryMustBeAnActivePostableLeaf() {
        for (id in listOf("sports", "nope", "vehicles.cars", "real_estate.housing")) {
            assertThat(Rules.validate(valid.copy(categoryId = id, attributes = emptyMap()), catalog))
                .containsExactly(FieldError("categoryId", Rule.INVALID))
        }
    }

    @Test
    fun requiredAttributesMustBePresent() {
        val errors = Rules.validate(valid.copy(attributes = mapOf("wheel_size" to "26\"")), catalog)
        assertThat(errors).containsExactly(FieldError("attributes.bike_type", Rule.REQUIRED))
    }

    @Test
    fun unknownAndMistypedAttributesAreRejected() {
        val errors = Rules.validate(
            valid.copy(attributes = valid.attributes + mapOf("ram_gb" to "8 GB", "electric" to "maybe", "wheel_size" to "99\"")),
            catalog,
        )
        assertThat(errors.map { it.field to it.rule }).containsExactly(
            "attributes.ram_gb" to Rule.INVALID,
            "attributes.electric" to Rule.INVALID,
            "attributes.wheel_size" to Rule.INVALID,
        )
    }

    @Test
    fun numberAttributesRespectTheirRange() {
        val computer = valid.copy(
            categoryId = "electronics.computers",
            attributes = mapOf("computer_brand" to "lenovo", "screen_inch" to "500"),
        )
        assertThat(Rules.validate(computer, catalog)).containsExactly(FieldError("attributes.screen_inch", Rule.OUT_OF_RANGE))
        assertThat(Rules.validate(computer.copy(attributes = mapOf("computer_brand" to "lenovo", "screen_inch" to "15")), catalog)).isEmpty()
    }

    @Test
    fun updateValidatesOnlyProvidedFields() {
        val bikes = catalog.category("sports.bikes")
        assertThat(Rules.validate(UpdateListingRequest(), bikes, catalog)).isEmpty()
        assertThat(Rules.validate(UpdateListingRequest(title = "ab"), bikes, catalog)).containsExactly(FieldError("title", Rule.TOO_SHORT))
    }

    @Test
    fun registerRules() {
        assertThat(Rules.validate(RegisterRequest("ali@example.com", "password1", "Ali", acceptedPrivacyNotice = true))).isEmpty()
        val errors = Rules.validate(RegisterRequest("not-an-email", "short", "A"))
        assertThat(errors.map { it.field to it.rule }).containsExactly(
            "email" to Rule.INVALID,
            "password" to Rule.TOO_SHORT,
            "displayName" to Rule.TOO_SHORT,
            "acceptedPrivacyNotice" to Rule.REQUIRED,
        )
    }

    @Test
    fun passwordIsNotTrimmed() {
        // Eight characters including spaces must count as eight.
        assertThat(Rules.validate(RegisterRequest("a@b.co", "  pass  ", "Ali", acceptedPrivacyNotice = true))).isEmpty()
    }

    @Test
    fun messageRules() {
        assertThat(Rules.validateMessage("  ")).containsExactly(FieldError("text", Rule.REQUIRED))
        assertThat(Rules.validateMessage("Merhaba")).isEmpty()
        assertThat(Rules.validateMessage("x".repeat(Rules.MESSAGE_MAX + 1))).containsExactly(FieldError("text", Rule.TOO_LONG))
    }
}
