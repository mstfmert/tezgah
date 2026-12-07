package io.github.mstfmert.tezgah.shared

import kotlinx.serialization.Serializable

@Serializable
data class FieldError(val field: String, val rule: Rule) {
    @Serializable
    enum class Rule { REQUIRED, TOO_SHORT, TOO_LONG, OUT_OF_RANGE, INVALID }
}

/**
 * Validation rules used by both the app (instant form feedback) and the server (the source of
 * truth). Keeping them in one place means the two can never disagree.
 */
object Rules {
    const val TITLE_MIN = 5
    const val TITLE_MAX = 80
    const val DESCRIPTION_MIN = 10
    const val DESCRIPTION_MAX = 2000
    const val PRICE_MAX_KURUS = 100_000_000_00L // 100 million TL
    const val CITY_MAX = 40
    const val MAX_PHOTOS = 6
    const val MESSAGE_MAX = 1000
    const val PASSWORD_MIN = 8
    const val PASSWORD_MAX = 128
    const val NAME_MIN = 2
    const val NAME_MAX = 40

    private val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$")

    fun validate(request: CreateListingRequest): List<FieldError> = buildList {
        text("title", request.title, TITLE_MIN, TITLE_MAX)
        text("description", request.description, DESCRIPTION_MIN, DESCRIPTION_MAX)
        price(request.priceKurus)
        text("city", request.city, 1, CITY_MAX)
    }

    fun validate(request: UpdateListingRequest): List<FieldError> = buildList {
        request.title?.let { text("title", it, TITLE_MIN, TITLE_MAX) }
        request.description?.let { text("description", it, DESCRIPTION_MIN, DESCRIPTION_MAX) }
        request.priceKurus?.let { price(it) }
    }

    fun validate(request: RegisterRequest): List<FieldError> = buildList {
        email(request.email)
        text("password", request.password, PASSWORD_MIN, PASSWORD_MAX, trim = false)
        text("displayName", request.displayName, NAME_MIN, NAME_MAX)
    }

    fun validateMessage(text: String): List<FieldError> = buildList {
        text("text", text, 1, MESSAGE_MAX)
    }

    private fun MutableList<FieldError>.email(value: String) {
        val v = value.trim()
        when {
            v.isEmpty() -> add(FieldError("email", FieldError.Rule.REQUIRED))
            v.length > 254 || !emailRegex.matches(v) -> add(FieldError("email", FieldError.Rule.INVALID))
        }
    }

    private fun MutableList<FieldError>.price(kurus: Long) {
        if (kurus < 0 || kurus > PRICE_MAX_KURUS) add(FieldError("price", FieldError.Rule.OUT_OF_RANGE))
    }

    private fun MutableList<FieldError>.text(
        field: String,
        value: String,
        min: Int,
        max: Int,
        trim: Boolean = true,
    ) {
        val v = if (trim) value.trim() else value
        when {
            v.isEmpty() -> add(FieldError(field, FieldError.Rule.REQUIRED))
            v.length < min -> add(FieldError(field, FieldError.Rule.TOO_SHORT))
            v.length > max -> add(FieldError(field, FieldError.Rule.TOO_LONG))
        }
    }
}
