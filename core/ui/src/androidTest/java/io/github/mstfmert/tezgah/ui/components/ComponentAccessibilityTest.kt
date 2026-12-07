package io.github.mstfmert.tezgah.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.tryPerformAccessibilityChecks
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.ui.theme.TezgahTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Google's Accessibility Test Framework over the shared components, in light and dark theme:
 * touch target size, contrast, labels and duplicate descriptions. Any finding fails the test.
 */
@RunWith(AndroidJUnit4::class)
class ComponentAccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    @Before
    fun enableChecks() = compose.enableAccessibilityChecks()

    private fun check(dark: Boolean) {
        compose.setContent {
            TezgahTheme(dark = dark) {
                Column {
                    ScreenTitle("Saved")
                    ListingCard(listing("1", title = "Masa lambası"), onClick = {}, onToggleFavorite = {})
                    SettingsRow(Icons.Outlined.Settings, "Signed-in devices", onClick = {}, subtitle = "2 devices")
                    SwitchRow(Icons.Outlined.Campaign, "Marketing messages", checked = true, onCheckedChange = {})
                    PrimaryButton("Publish", onClick = {})
                    MessageState(Icons.Outlined.SearchOff, "Nothing here yet", body = "Try another word.")
                }
            }
        }
        compose.onRoot().tryPerformAccessibilityChecks()
    }

    @Test
    fun lightThemePassesTheChecks() = check(dark = false)

    @Test
    fun darkThemePassesTheChecks() = check(dark = true)
}
