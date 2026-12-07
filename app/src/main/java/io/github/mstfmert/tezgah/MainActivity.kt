package io.github.mstfmert.tezgah

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.core.net.toUri
import dagger.hilt.android.AndroidEntryPoint
import io.github.mstfmert.tezgah.notify.DeepLinks
import io.github.mstfmert.tezgah.notify.SavedSearchAlertScheduler
import io.github.mstfmert.tezgah.ui.TezgahRoot
import io.github.mstfmert.tezgah.ui.theme.TezgahTheme
import io.github.mstfmert.tezgah.widget.SavedSearchesWidget

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) intent = intent.withPushLink()
        enableEdgeToEdge()
        setContent {
            TezgahTheme {
                // Test tags double as resource ids so the baseline-profile journeys can find the feed.
                Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
                    TezgahRoot()
                }
            }
        }
    }

    // Leaving the app: opening, saving or deleting a search may have changed what the home-screen
    // widget should show, so fetch fresh counts for it (only when one is placed).
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && SavedSearchesWidget.isPlaced(this)) SavedSearchAlertScheduler.refreshNow(this)
    }

    // singleTop: a link opened while the app is in front arrives here. Keeping it as the current intent
    // lets the navigation graph pick it up even if it is not on screen yet (still loading).
    override fun onNewIntent(intent: Intent) {
        val linked = intent.withPushLink()
        super.onNewIntent(linked)
        setIntent(linked)
    }

    /**
     * A tap on a push that Android showed while the app was in the background opens the launcher
     * activity with the message data as extras; turn it into the chat link the graph understands.
     */
    private fun Intent.withPushLink(): Intent {
        val conversationId = DeepLinks.conversationFromPush(getStringExtra(DeepLinks.PUSH_TYPE), getStringExtra(DeepLinks.PUSH_CONVERSATION))
            ?: return this
        // Same launch flags as the original: with NEW_TASK the graph builds a back stack, so Back leads home.
        return Intent(Intent.ACTION_VIEW, DeepLinks.chat(conversationId).toUri(), this@MainActivity, MainActivity::class.java)
            .addFlags(flags)
    }
}
