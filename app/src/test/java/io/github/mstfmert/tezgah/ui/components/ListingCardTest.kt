package io.github.mstfmert.tezgah.ui.components

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import io.github.mstfmert.tezgah.listing
import io.github.mstfmert.tezgah.ui.theme.TezgahTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class ListingCardTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `shows price and title, and the heart and the card are separate targets`() {
        var opened = 0
        var toggled = 0
        compose.setContent {
            TezgahTheme(dark = false) {
                ListingCard(listing(1, title = "Masa lambası"), onClick = { opened++ }, onToggleFavorite = { toggled++ })
            }
        }

        compose.onNodeWithText("Masa lambası").assertIsDisplayed()
        compose.onNodeWithText("₺100", substring = true).assertIsDisplayed()

        compose.onNodeWithContentDescription("Add to favorites").performClick()
        assertThat(toggled).isEqualTo(1)
        assertThat(opened).isEqualTo(0)

        compose.onNodeWithText("Masa lambası").performClick()
        assertThat(opened).isEqualTo(1)
    }

    @Test
    fun `a favorite listing offers to remove it`() {
        compose.setContent {
            TezgahTheme(dark = false) {
                ListingCard(listing(1, favorite = true), onClick = {}, onToggleFavorite = {})
            }
        }
        compose.onNodeWithContentDescription("Remove from favorites").assertIsDisplayed()
    }

    @Test
    fun `no heart for the seller's own listings`() {
        compose.setContent {
            TezgahTheme(dark = false) {
                ListingCard(listing(1), onClick = {}, onToggleFavorite = null)
            }
        }
        compose.onNodeWithContentDescription("Add to favorites").assertDoesNotExist()
    }
}
