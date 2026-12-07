package io.github.mstfmert.tezgah

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
                TezgahRoot()
            }
        }
    }
}
