package io.github.mstfmert.tezgah.ui.components

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Asks for a store rating at a good moment (an item just sold). The app provides the Google Play
 * version; previews and tests get one that does nothing.
 */
fun interface InAppReview {
    fun request()
}

val LocalInAppReview = staticCompositionLocalOf { InAppReview {} }
