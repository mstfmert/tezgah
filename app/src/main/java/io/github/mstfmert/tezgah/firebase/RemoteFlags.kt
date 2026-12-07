package io.github.mstfmert.tezgah.firebase

import android.content.Context
import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Settings that can be changed from the Firebase console without a release (Remote Config).
 * Every value has a default in code, used before the first fetch and in builds without Firebase.
 */
@Singleton
class RemoteFlags @Inject constructor(@ApplicationContext private val context: Context) {
    private val config: FirebaseRemoteConfig? by lazy {
        if (FirebaseSetup.isConfigured(context)) FirebaseRemoteConfig.getInstance() else null
    }

    /** Fetches new values; they take effect from the next start (fetched values are activated then). */
    fun start() {
        config?.apply {
            setDefaultsAsync(DEFAULTS)
            fetchAndActivate()
        }
    }

    /** How often saved searches are checked for new listings, in hours (WorkManager allows no less than 15 minutes). */
    val savedSearchCheckHours: Long
        get() = long(KEY_ALERT_HOURS, DEFAULT_ALERT_HOURS).coerceIn(1, MAX_ALERT_HOURS)

    /** Whether to ask for a Play rating after a sale; can be paused if a release misbehaves. */
    val inAppReviewEnabled: Boolean
        get() = config?.getValue(KEY_REVIEW)?.takeIf { it.source != FirebaseRemoteConfig.VALUE_SOURCE_STATIC }?.asBoolean() ?: true

    // A value whose source is STATIC means neither a fetched value nor a default has arrived yet.
    private fun long(key: String, default: Long): Long =
        config?.getValue(key)?.takeIf { it.source != FirebaseRemoteConfig.VALUE_SOURCE_STATIC }?.asLong() ?: default

    private companion object {
        const val KEY_ALERT_HOURS = "saved_search_check_hours"
        const val KEY_REVIEW = "in_app_review_enabled"
        const val DEFAULT_ALERT_HOURS = 3L
        const val MAX_ALERT_HOURS = 24L
        val DEFAULTS = mapOf<String, Any>(KEY_ALERT_HOURS to DEFAULT_ALERT_HOURS, KEY_REVIEW to true)
    }
}
