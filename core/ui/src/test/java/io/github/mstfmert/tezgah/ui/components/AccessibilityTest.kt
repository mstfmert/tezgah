package io.github.mstfmert.tezgah.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.ui.theme.TezgahTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** What TalkBack users get from the shared components: roles, states, headings, labelled tap targets of 48 dp. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class AccessibilityTest {
    @get:Rule
    val compose = createComposeRule()

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Test
    fun `a switch row is one toggle with the switch role, not a button next to a switch`() {
        compose.setContent {
            TezgahTheme(dark = false) {
                var on by remember { mutableStateOf(false) }
                SwitchRow(Icons.Outlined.Campaign, "Marketing messages", checked = on, onCheckedChange = { on = it }, subtitle = "Now and then")
            }
        }

        assertThat(compose.onAllNodes(isToggleable()).fetchSemanticsNodes()).hasSize(1)
        val row = compose.onNodeWithText("Marketing messages", useUnmergedTree = false)
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        row.assertIsOff()
        row.performClick()
        row.assertIsOn()
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.On))
    }

    @Test
    fun `screen titles and section titles are headings, so TalkBack can jump between them`() {
        compose.setContent {
            TezgahTheme(dark = false) {
                Column {
                    ScreenTitle("Saved")
                    SectionTitle("Recently viewed")
                    SectionHeader("Privacy")
                }
            }
        }

        compose.onNodeWithText("Saved").assert(isHeading)
        compose.onNodeWithText("Recently viewed").assert(isHeading)
        compose.onNodeWithText("PRIVACY").assert(isHeading)
    }

    @Test
    fun `every tap target in settings rows and listing cards is labelled and at least 48 dp`() {
        compose.setContent {
            TezgahTheme(dark = false) {
                Column {
                    SettingsRow(Icons.Outlined.Settings, "Sessions", onClick = {})
                    ListingCard(listing("1", title = "Masa lambası"), onClick = {}, onToggleFavorite = {})
                }
            }
        }
        assertTapTargetsAccessible()
    }

    /** Each node that reacts to a tap has something for TalkBack to read and is big enough to hit. */
    private fun assertTapTargetsAccessible() {
        val minPx = with(compose.density) { 48.dp.toPx() } - 0.5f
        val targets = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)).fetchSemanticsNodes()
        assertThat(targets).isNotEmpty()
        for (node in targets) {
            val config = node.config
            val label = config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
                config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
            assertWithMessage("tap target without a label: $config").that(label.any { it.isNotBlank() }).isTrue()
            val size = node.touchBoundsInRoot
            assertWithMessage("tap target smaller than 48 dp: $label ${size.width}x${size.height}")
                .that(minOf(size.width, size.height)).isAtLeast(minPx)
        }
    }
}
