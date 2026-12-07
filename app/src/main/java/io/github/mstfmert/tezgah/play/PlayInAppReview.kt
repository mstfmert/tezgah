package io.github.mstfmert.tezgah.play

import android.app.Activity
import android.content.Context
import androidx.core.content.edit
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.google.android.play.core.review.ReviewManagerFactory
import io.github.mstfmert.tezgah.ui.components.InAppReview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Google Play's in-app rating sheet. Play decides whether it actually appears; on top of that the
 * app asks at most once every few months, so a busy seller isn't asked after every sale.
 */
class PlayInAppReview(private val activity: Activity, private val scope: CoroutineScope) : InAppReview {
    private val manager = ReviewManagerFactory.create(activity)
    private val prefs = activity.getSharedPreferences("in_app_review", Context.MODE_PRIVATE)

    override fun request() {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong(KEY_LAST, 0) < MIN_GAP_MS) return
        scope.launch {
            // Fails without Play (debug builds, other stores): there is simply no prompt then.
            runCatching {
                val info = manager.requestReview()
                manager.launchReview(activity, info)
                prefs.edit { putLong(KEY_LAST, now) }
            }
        }
    }

    private companion object {
        const val KEY_LAST = "last_asked"
        val MIN_GAP_MS = TimeUnit.DAYS.toMillis(120)
    }
}
