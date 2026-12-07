package io.github.mstfmert.tezgah.shared

import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.shared.FieldError.Rule
import org.junit.Test

class RulesTest {
    private val valid = CreateListingRequest(
        title = "Bisiklet 26 jant",
        description = "Az kullanılmış, bakımlı.",
        priceKurus = 3_500_00,
        category = Category.HOBBY,
        condition = ItemCondition.GOOD,
        city = "İstanbul",
    )

    @Test
    fun validListingHasNoErrors() {
        assertThat(Rules.validate(valid)).isEmpty()
    }

    @Test
    fun titleIsTrimmedBeforeLengthCheck() {
        assertThat(Rules.validate(valid.copy(title = "   abc   ")))
            .containsExactly(FieldError("title", Rule.TOO_SHORT))
    }

    @Test
    fun blankFieldsAreRequired() {
        val errors = Rules.validate(valid.copy(title = " ", description = "", city = ""))
        assertThat(errors.map { it.field to it.rule }).containsExactly(
            "title" to Rule.REQUIRED,
            "description" to Rule.REQUIRED,
            "city" to Rule.REQUIRED,
        )
    }

    @Test
    fun priceMustBeInRange() {
        assertThat(Rules.validate(valid.copy(priceKurus = -1))).containsExactly(FieldError("price", Rule.OUT_OF_RANGE))
        assertThat(Rules.validate(valid.copy(priceKurus = Rules.PRICE_MAX_KURUS + 1)))
            .containsExactly(FieldError("price", Rule.OUT_OF_RANGE))
        assertThat(Rules.validate(valid.copy(priceKurus = 0))).isEmpty()
    }

    @Test
    fun descriptionTooLong() {
        val errors = Rules.validate(valid.copy(description = "x".repeat(Rules.DESCRIPTION_MAX + 1)))
        assertThat(errors).containsExactly(FieldError("description", Rule.TOO_LONG))
    }

    @Test
    fun updateValidatesOnlyProvidedFields() {
        assertThat(Rules.validate(UpdateListingRequest())).isEmpty()
        assertThat(Rules.validate(UpdateListingRequest(title = "ab"))).containsExactly(FieldError("title", Rule.TOO_SHORT))
    }

    @Test
    fun registerRules() {
        assertThat(Rules.validate(RegisterRequest("ali@example.com", "password1", "Ali"))).isEmpty()
        val errors = Rules.validate(RegisterRequest("not-an-email", "short", "A"))
        assertThat(errors.map { it.field to it.rule }).containsExactly(
            "email" to Rule.INVALID,
            "password" to Rule.TOO_SHORT,
            "displayName" to Rule.TOO_SHORT,
        )
    }

    @Test
    fun passwordIsNotTrimmed() {
        // Eight characters including spaces must count as eight.
        assertThat(Rules.validate(RegisterRequest("a@b.co", "  pass  ", "Ali"))).isEmpty()
    }

    @Test
    fun messageRules() {
        assertThat(Rules.validateMessage("  ")).containsExactly(FieldError("text", Rule.REQUIRED))
        assertThat(Rules.validateMessage("Merhaba")).isEmpty()
        assertThat(Rules.validateMessage("x".repeat(Rules.MESSAGE_MAX + 1))).containsExactly(FieldError("text", Rule.TOO_LONG))
    }
}
