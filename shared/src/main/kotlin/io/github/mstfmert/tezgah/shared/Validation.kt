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
    const val DISTRICT_MAX = 40
    const val MAX_PHOTOS = 8
    const val MESSAGE_MAX = 1000
    const val PASSWORD_MIN = 8
    const val PASSWORD_MAX = 128
    const val NAME_MIN = 2
    const val NAME_MAX = 40
    const val REPORT_DETAILS_MAX = 500
    const val MAX_ATTRIBUTES = 20
    const val MAX_SAVED_SEARCHES = 20
    const val SAVED_SEARCH_NEW_CAP = 20

    private val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]{2,}$")

    fun validate(request: CreateListingRequest, catalog: CatalogDto): List<FieldError> = buildList {
        text("title", request.title, TITLE_MIN, TITLE_MAX)
        text("description", request.description, DESCRIPTION_MIN, DESCRIPTION_MAX)
        price(request.priceKurus)
        text("city", request.city, 1, CITY_MAX)
        if (request.district.trim().length > DISTRICT_MAX) add(FieldError("district", FieldError.Rule.TOO_LONG))
        val category = catalog.category(request.categoryId)
        if (category == null || !catalog.isLeaf(category.id) || category !in catalog.postableLeaves()) {
            add(FieldError("categoryId", FieldError.Rule.INVALID))
        } else {
            attributes(category, request.attributes, catalog, requireAll = true)
        }
    }

    fun validate(request: UpdateListingRequest, category: CategoryDto?, catalog: CatalogDto): List<FieldError> = buildList {
        request.title?.let { text("title", it, TITLE_MIN, TITLE_MAX) }
        request.description?.let { text("description", it, DESCRIPTION_MIN, DESCRIPTION_MAX) }
        request.priceKurus?.let { price(it) }
        if (request.attributes != null && category != null) attributes(category, request.attributes, catalog, requireAll = true)
    }

    fun validate(request: RegisterRequest): List<FieldError> = buildList {
        email(request.email)
        text("password", request.password, PASSWORD_MIN, PASSWORD_MAX, trim = false)
        text("displayName", request.displayName, NAME_MIN, NAME_MAX)
        if (!request.acceptedPrivacyNotice) add(FieldError("acceptedPrivacyNotice", FieldError.Rule.REQUIRED))
    }

    fun validateMessage(text: String): List<FieldError> = buildList {
        text("text", text, 1, MESSAGE_MAX)
    }

    /** The lowest offer, as a share of the asking price: anything under it is a lowball the seller never sees. */
    const val OFFER_MIN_PERCENT = 20

    const val PHONE_CODE_LENGTH = 6
    const val PHONE_CODE_TTL_SECONDS = 300L
    const val PHONE_CODE_RESEND_SECONDS = 60L
    const val PHONE_CODE_MAX_ATTEMPTS = 5

    /** Codes one number can be sent in an hour, whatever the reason. */
    const val PHONE_CODES_PER_HOUR = 5

    /** The lowest amount a buyer may offer for [priceKurus]. */
    fun minOffer(priceKurus: Long): Long = (priceKurus * OFFER_MIN_PERCENT + 99) / 100

    /** An offer must be below the asking price (otherwise just message) and not a lowball. */
    fun validateOffer(amountKurus: Long, priceKurus: Long): List<FieldError> = buildList {
        when {
            amountKurus <= 0 -> add(FieldError("amountKurus", FieldError.Rule.REQUIRED))
            amountKurus >= priceKurus -> add(FieldError("amountKurus", FieldError.Rule.OUT_OF_RANGE))
            amountKurus < minOffer(priceKurus) -> add(FieldError("amountKurus", FieldError.Rule.TOO_SHORT))
        }
    }

    fun validate(request: ReportRequest): List<FieldError> = buildList {
        if (request.targetId.isBlank()) add(FieldError("targetId", FieldError.Rule.REQUIRED))
        if (request.details.length > REPORT_DETAILS_MAX) add(FieldError("details", FieldError.Rule.TOO_LONG))
    }

    /**
     * Checks listing attributes against the category: unknown keys are rejected (so nobody can
     * store arbitrary data), required ones must be present, and each value must fit its type.
     */
    fun validateAttributes(category: CategoryDto, values: Map<String, String>, catalog: CatalogDto): List<FieldError> =
        buildList { attributes(category, values, catalog, requireAll = true) }

    private fun MutableList<FieldError>.attributes(
        category: CategoryDto,
        values: Map<String, String>,
        catalog: CatalogDto,
        requireAll: Boolean,
    ) {
        if (values.size > MAX_ATTRIBUTES) {
            add(FieldError("attributes", FieldError.Rule.TOO_LONG))
            return
        }
        val allowed = category.attributes.associateBy { it.key }
        for ((key, raw) in values) {
            val field = "attributes.$key"
            val definition = catalog.attribute(key)
            if (key !in allowed || definition == null) {
                add(FieldError(field, FieldError.Rule.INVALID))
                continue
            }
            val value = raw.trim()
            if (value.isEmpty()) continue
            when (definition.type) {
                AttributeType.TEXT -> if (value.length > definition.maxLength) add(FieldError(field, FieldError.Rule.TOO_LONG))

                AttributeType.SELECT -> if (definition.options.none { it.value == value }) add(FieldError(field, FieldError.Rule.INVALID))

                AttributeType.BOOLEAN -> if (value != "true" && value != "false") add(FieldError(field, FieldError.Rule.INVALID))

                AttributeType.NUMBER -> {
                    val number = value.toLongOrNull()
                    when {
                        number == null -> add(FieldError(field, FieldError.Rule.INVALID))
                        definition.min != null && number < definition.min -> add(FieldError(field, FieldError.Rule.OUT_OF_RANGE))
                        definition.max != null && number > definition.max -> add(FieldError(field, FieldError.Rule.OUT_OF_RANGE))
                    }
                }
            }
        }
        if (requireAll) {
            for (attribute in category.attributes) {
                if (attribute.required && values[attribute.key].isNullOrBlank()) {
                    add(FieldError("attributes.${attribute.key}", FieldError.Rule.REQUIRED))
                }
            }
        }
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
