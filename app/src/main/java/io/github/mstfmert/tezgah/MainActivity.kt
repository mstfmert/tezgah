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
import dagger.hilt.android.AndroidEntryPoint
import io.github.mstfmert.tezgah.ui.TezgahRoot
import io.github.mstfmert.tezgah.ui.theme.TezgahTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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

    // singleTop: a link opened while the app is in front arrives here. Keeping it as the current intent
    // lets the navigation graph pick it up even if it is not on screen yet (still loading).
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}
