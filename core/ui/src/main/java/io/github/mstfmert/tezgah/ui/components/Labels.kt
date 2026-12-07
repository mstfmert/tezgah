package io.github.mstfmert.tezgah.ui.components

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CarRepair
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Chair
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.ChildCare
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Handyman
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Pets
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import io.github.mstfmert.tezgah.core.data.BuildConfig
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.shared.AttributeDto
import io.github.mstfmert.tezgah.shared.CategoryDto
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.OptionDto
import io.github.mstfmert.tezgah.shared.ReportReason
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SafetyFlag
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.shared.SystemMessageCode
import io.github.mstfmert.tezgah.shared.display
import java.io.IOException

/** True when the app is showing Turkish; catalog names come in Turkish and English. */
@Composable
@ReadOnlyComposable
fun isTurkish(): Boolean = LocalConfiguration.current.locales[0]?.language == "tr"

@Composable
@ReadOnlyComposable
fun CategoryDto.label(): String = if (isTurkish()) nameTr else nameEn

@Composable
@ReadOnlyComposable
fun AttributeDto.label(): String = if (isTurkish()) labelTr else labelEn

@Composable
@ReadOnlyComposable
fun OptionDto.label(): String = if (isTurkish()) tr else en

/** A stored attribute value as people read it: the option's label, "Yes"/"No", or the number with its unit. */
@Composable
fun AttributeDto.display(value: String): String = when {
    options.isNotEmpty() -> options.firstOrNull { it.value == value }?.label() ?: value
    value == "true" -> stringResource(R.string.yes)
    value == "false" -> stringResource(R.string.no)
    else -> display(value, isTurkish()) ?: value
}

val CategoryDto.iconVector: ImageVector
    get() = when (icon) {
        "devices" -> Icons.Outlined.Devices
        "chair" -> Icons.Outlined.Chair
        "kitchen" -> Icons.Outlined.Kitchen
        "apparel" -> Icons.Outlined.Checkroom
        "child" -> Icons.Outlined.ChildCare
        "sports" -> Icons.Outlined.SportsSoccer
        "book" -> Icons.Outlined.Book
        "handyman" -> Icons.Outlined.Handyman
        "pets" -> Icons.Outlined.Pets
        "spa" -> Icons.Outlined.Spa
        "car_repair" -> Icons.Outlined.CarRepair
        "car" -> Icons.Outlined.DirectionsCar
        "house" -> Icons.Outlined.Home
        "work" -> Icons.Outlined.WorkOutline
        else -> Icons.Outlined.Category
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
val ItemCondition.hint: Int
    get() = when (this) {
        ItemCondition.NEW -> R.string.condition_new_hint
        ItemCondition.LIKE_NEW -> R.string.condition_like_new_hint
        ItemCondition.GOOD -> R.string.condition_good_hint
        ItemCondition.FAIR -> R.string.condition_fair_hint
    }

@get:StringRes
val SortOrder.label: Int
    get() = when (this) {
        SortOrder.NEWEST -> R.string.sort_newest
        SortOrder.PRICE_ASC -> R.string.sort_price_asc
        SortOrder.PRICE_DESC -> R.string.sort_price_desc
    }

@get:StringRes
val ReportReason.label: Int
    get() = when (this) {
        ReportReason.SCAM -> R.string.report_scam
        ReportReason.FAKE_LISTING -> R.string.report_fake
        ReportReason.PROHIBITED_ITEM -> R.string.report_prohibited
        ReportReason.HARASSMENT -> R.string.report_harassment
        ReportReason.SPAM -> R.string.report_spam
        ReportReason.OTHER -> R.string.report_other
    }

@get:StringRes
val SystemMessageCode.text: Int
    get() = when (this) {
        SystemMessageCode.SAFETY_TIPS -> R.string.system_safety_tips
        SystemMessageCode.LISTING_SOLD -> R.string.system_listing_sold
        SystemMessageCode.LISTING_REMOVED -> R.string.system_listing_removed
        SystemMessageCode.LISTING_PRICE_CHANGED -> R.string.system_price_changed
        SystemMessageCode.OFFER_ACCEPTED -> R.string.system_offer_accepted
        SystemMessageCode.OFFER_DECLINED -> R.string.system_offer_declined
    }

/** The warning shown to the person receiving a flagged message. */
@get:StringRes
val SafetyFlag.warning: Int
    get() = when (this) {
        SafetyFlag.PAYMENT_PAGE -> R.string.flag_payment_page
        SafetyFlag.ADVANCE_PAYMENT -> R.string.flag_advance_payment
        SafetyFlag.BANK_DETAILS -> R.string.flag_bank_details
        SafetyFlag.OFF_PLATFORM -> R.string.flag_off_platform
        SafetyFlag.EXTERNAL_LINK -> R.string.flag_external_link
        SafetyFlag.ID_NUMBER -> R.string.flag_id_number
        SafetyFlag.CONTACT_INFO -> R.string.flag_contact_info
    }

/** Most serious first, so a message shows the one warning that matters most. */
val SafetyFlag.severity: Int
    get() = when (this) {
        SafetyFlag.PAYMENT_PAGE -> 0
        SafetyFlag.ADVANCE_PAYMENT -> 1
        SafetyFlag.BANK_DETAILS -> 2
        SafetyFlag.ID_NUMBER -> 3
        SafetyFlag.OFF_PLATFORM -> 4
        SafetyFlag.EXTERNAL_LINK -> 5
        SafetyFlag.CONTACT_INFO -> 6
    }

/** A user-facing message for any failure, kept as a resource id so ViewModels stay Android-free. */
@StringRes
fun Throwable.messageRes(): Int = when (this) {
    is IOException -> R.string.error_network

    is ApiError -> when {
        code == "invalid_credentials" -> R.string.error_credentials
        code == "account_suspended" -> R.string.error_account_suspended
        code == "email_taken" -> R.string.error_email_taken
        code == "links_restricted" -> R.string.error_links_restricted
        code == "wrong_password" -> R.string.error_wrong_password
        code == "listing_not_active" -> R.string.error_listing_not_active
        code == "image_too_large" -> R.string.error_too_large
        code == "offer_closed" -> R.string.error_offer_closed
        code == "fixed_price" -> R.string.error_fixed_price
        code == "too_many_saved_searches" -> R.string.error_too_many_saved_searches
        code == "phone_taken" -> R.string.error_phone_taken
        code == "wrong_code" -> R.string.error_wrong_code
        code == "code_expired" -> R.string.error_code_expired
        code == "code_cooldown" -> R.string.error_code_cooldown
        code == "too_many_codes" -> R.string.error_too_many_codes
        code == "integrity_failed" -> R.string.error_integrity
        code == "rate_limited" || status == 429 -> R.string.error_rate_limited
        status == 403 -> R.string.error_forbidden
        status == 401 -> R.string.error_signed_out
        status == 404 -> R.string.error_not_found
        status == 413 -> R.string.error_too_large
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
        "district" -> 0 to Rules.DISTRICT_MAX
        "details" -> 0 to Rules.REPORT_DETAILS_MAX
        else -> 1 to Rules.MESSAGE_MAX
    }
    return when (rule) {
        FieldError.Rule.REQUIRED -> stringResource(if (field == "acceptedPrivacyNotice") R.string.error_privacy_required else R.string.error_required)
        FieldError.Rule.TOO_SHORT -> stringResource(R.string.error_too_short, min)
        FieldError.Rule.TOO_LONG -> stringResource(R.string.error_too_long, max)
        FieldError.Rule.OUT_OF_RANGE -> stringResource(if (field == "price") R.string.error_price else R.string.error_out_of_range)
        FieldError.Rule.INVALID -> stringResource(if (field == "email") R.string.error_invalid_email else R.string.error_invalid)
    }
}

fun List<FieldError>.forField(name: String): FieldError? = firstOrNull { it.field == name }

/** Turns a server path like `/media/p/ab/x_t.jpg` into a full URL. */
fun imageUrl(path: String?): String? = path?.let { if (it.startsWith("http")) it else BuildConfig.API_BASE_URL.trimEnd('/') + it }

fun serverUrl(path: String): String = BuildConfig.API_BASE_URL.trimEnd('/') + path
