package io.github.mstfmert.tezgah

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.mstfmert.tezgah.core.ui.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The real app on a device: the bottom bar moves between tabs and system back returns to Explore.
 * Holds whether or not a server is reachable and whether or not someone is signed in.
 */
@RunWith(AndroidJUnit4::class)
class AppNavigationTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private fun label(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun tab(id: Int) = compose.onNode(isSelectable() and hasText(label(id)))

    @Test
    fun startsOnExploreWithTheSearchField() {
        tab(R.string.nav_home).assertIsSelected()
        compose.onNodeWithTag("search").assertIsDisplayed()
    }

    @Test
    fun bottomBarSwitchesTabsAndBackReturnsToExplore() {
        for (id in listOf(R.string.nav_favorites, R.string.nav_chats, R.string.nav_profile)) {
            tab(id).performClick()
            tab(id).assertIsSelected()
        }

        Espresso.pressBack()

        tab(R.string.nav_home).assertIsSelected()
        compose.onNodeWithTag("search").assertIsDisplayed()
    }
}
