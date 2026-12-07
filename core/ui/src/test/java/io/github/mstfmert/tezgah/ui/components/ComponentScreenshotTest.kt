package io.github.mstfmert.tezgah.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.ui.theme.TezgahTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Golden images of the shared components in light and dark theme. A change to spacing, color or type
 * shows up as an image diff in review; `recordRoborazziDebug` accepts it.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ComponentScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    // Fonts render slightly differently between machines; a real layout change moves far more pixels.
    private val options = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f))

    private fun snapshot(name: String, content: @Composable () -> Unit) {
        // One composition per test: the theme switches in place.
        var dark by mutableStateOf(false)
        compose.setContent {
            TezgahTheme(dark = dark) {
                Column(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) { content() }
            }
        }
        for (theme in listOf(false, true)) {
            dark = theme
            compose.waitForIdle()
            compose.onRoot().captureRoboImage("src/test/screenshots/${name}_${if (theme) "dark" else "light"}.png", roborazziOptions = options)
        }
    }

    @Test
    fun listingCards() = snapshot("listing_cards") {
        Row {
            ListingCard(listing("1", title = "Masa lambası"), onClick = {}, onToggleFavorite = {}, modifier = Modifier.width(180.dp))
            ListingCard(
                listing("2", title = "Bisiklet, 26 jant", favorite = true).copy(status = ListingStatus.RESERVED, negotiable = false),
                onClick = {},
                onToggleFavorite = {},
                modifier = Modifier.padding(start = 12.dp).width(180.dp),
            )
        }
    }

    @Test
    fun settingsGroup() = snapshot("settings_group") {
        SectionHeader("Privacy")
        GroupCard {
            SwitchRow(Icons.Outlined.Campaign, "Marketing messages", checked = true, onCheckedChange = {}, subtitle = "News and offers now and then")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow(Icons.Outlined.Devices, "Signed-in devices", onClick = {}, subtitle = "2 devices")
        }
    }

    @Test
    fun buttons() = snapshot("buttons") {
        PrimaryButton("Publish", onClick = {})
        SecondaryButton("Save draft", onClick = {}, modifier = Modifier.padding(top = 12.dp))
        PrimaryButton("Publishing", onClick = {}, loading = true, modifier = Modifier.padding(top = 12.dp))
    }

    @Test
    fun emptyState() = snapshot("empty_state") {
        MessageState(Icons.Outlined.SearchOff, "Nothing here yet", body = "Try another word or clear the filters.") {
            SecondaryButton("Clear filters", onClick = {})
        }
    }
}
