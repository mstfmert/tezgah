package io.github.mstfmert.tezgah.ui.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.github.mstfmert.tezgah.BuildConfig
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SortOrder
import java.io.IOException

@get:StringRes
val Category.label: Int
    get() = when (this) {
        Category.ELECTRONICS -> R.string.category_electronics
        Category.HOME -> R.string.category_home
        Category.FASHION -> R.string.category_fashion
        Category.VEHICLES -> R.string.category_vehicles
        Category.HOBBY -> R.string.category_hobby
        Category.BOOKS -> R.string.category_books
        Category.KIDS -> R.string.category_kids
        Category.OTHER -> R.string.category_other
    }

@get:StringRes
val ItemCondition.label: Int
    get() = when (this) {
        ItemCondition.NEW -> R.string.condition_new
        ItemCondition.LIKE_NEW -> R.string.condition_like_new
        ItemCondition.GOOD -> R.string.condition_good
        ItemCondition.FAIR -> R.string.condition_fair
    }

@get:StringRes
val SortOrder.label: Int
    get() = when (this) {
        SortOrder.NEWEST -> R.string.sort_newest
        SortOrder.PRICE_ASC -> R.string.sort_price_asc
        SortOrder.PRICE_DESC -> R.string.sort_price_desc
    }

/** A user-facing message for any failure, kept as a resource id so ViewModels stay Android-free. */
@StringRes
fun Throwable.messageRes(): Int = when (this) {
    is IOException -> R.string.error_network
    is ApiError -> when (code) {
        "invalid_credentials" -> R.string.error_credentials
        "email_taken" -> R.string.error_email_taken
        "rate_limited" -> R.string.error_rate_limited
        else -> R.string.error_generic
    }
    else -> R.string.error_generic
}

/** Text for a validation error on a form field; limits come from the shared rules. */
@Composable
fun FieldError.text(): String {
    val (min, max) = when (field) {
        "title" -> Rules.TITLE_MIN to Rules.TITLE_MAX
        "description" -> Rules.DESCRIPTION_MIN to Rules.DESCRIPTION_MAX
        "password" -> Rules.PASSWORD_MIN to Rules.PASSWORD_MAX
        "displayName" -> Rules.NAME_MIN to Rules.NAME_MAX
        "city" -> 1 to Rules.CITY_MAX
        else -> 1 to Rules.MESSAGE_MAX
    }
    return when (rule) {
        FieldError.Rule.REQUIRED -> stringResource(R.string.error_required)
        FieldError.Rule.TOO_SHORT -> stringResource(R.string.error_too_short, min)
        FieldError.Rule.TOO_LONG -> stringResource(R.string.error_too_long, max)
        FieldError.Rule.OUT_OF_RANGE -> stringResource(R.string.error_out_of_range)
        FieldError.Rule.INVALID -> stringResource(R.string.error_invalid_email)
    }
}

fun List<FieldError>.forField(name: String): FieldError? = firstOrNull { it.field == name }

/** Turns a server path like `/images/a.jpg` into a full URL. */
fun imageUrl(path: String?): String? = path?.let { BuildConfig.API_BASE_URL.trimEnd('/') + it }
