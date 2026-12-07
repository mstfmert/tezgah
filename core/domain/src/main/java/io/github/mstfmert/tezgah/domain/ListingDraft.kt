package io.github.mstfmert.tezgah.domain

import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CreateListingRequest
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.Rules
import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * A listing as the seller is writing it, over three steps: photos, details, then price and place.
 * Serializable so a half-written listing survives process death.
 */
@Serializable
data class ListingDraft(
    /** Sent as the idempotency key: retrying "publish" can never post the listing twice. */
    val id: String = UUID.randomUUID().toString(),
    val step: Int = 0,
    /** Upload-ready JPEGs in app storage, already resized and stripped of EXIF location. */
    val photos: List<String> = emptyList(),
    val title: String = "",
    val description: String = "",
    val categoryId: String? = null,
    val condition: ItemCondition? = null,
    val attributes: Map<String, String> = emptyMap(),
    val price: String = "",
    val negotiable: Boolean = true,
    val city: String = "",
    val district: String = "",
) {
    val priceKurus: Long? get() = Money.parseLira(price)
    val isEmpty: Boolean get() = photos.isEmpty() && title.isBlank() && description.isBlank() && price.isBlank()

    fun toRequest() = CreateListingRequest(
        title = title.trim(),
        description = description.trim(),
        priceKurus = priceKurus ?: -1,
        categoryId = categoryId.orEmpty(),
        condition = condition ?: ItemCondition.GOOD,
        city = city.trim(),
        district = district.trim(),
        negotiable = negotiable,
        attributes = attributes.filterValues { it.isNotBlank() }.mapValues { it.value.trim() },
    )

    /** Validation errors for one step; the shared rules are the same ones the server applies. */
    fun errors(step: Int, catalog: CatalogDto): List<FieldError> = allErrors(catalog).filter { stepOf(it.field) == step }

    /** Every problem in the draft, one per field. */
    fun allErrors(catalog: CatalogDto): List<FieldError> = buildList {
        if (photos.isEmpty()) add(FieldError("photos", FieldError.Rule.REQUIRED))
        if (condition == null) add(FieldError("condition", FieldError.Rule.REQUIRED))
        addAll(
            Rules.validate(toRequest(), catalog).map {
                if (it.field == "price" && price.isBlank()) it.copy(rule = FieldError.Rule.REQUIRED) else it
            },
        )
        if (categoryId == null) {
            removeAll { it.field == "categoryId" }
            add(FieldError("categoryId", FieldError.Rule.REQUIRED))
        }
    }.distinctBy { it.field }

    companion object {
        const val LAST_STEP = 2

        /** Which step a field lives on, so an error (ours or the server's) can send the seller back to it. */
        fun stepOf(field: String): Int = when {
            field == "photos" -> 0
            field in setOf("title", "description", "categoryId", "condition", "attributes") || field.startsWith("attributes.") -> 1
            else -> LAST_STEP
        }
    }
}
