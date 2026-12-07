package io.github.mstfmert.tezgah.firebase

import android.content.Context
import androidx.core.os.bundleOf
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.preferencesDataStoreFile
import com.google.firebase.FirebaseApp
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.analytics.FirebaseAnalytics.ConsentStatus
import com.google.firebase.analytics.FirebaseAnalytics.ConsentType
import com.google.firebase.crashlytics.FirebaseCrashlytics
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mstfmert.tezgah.data.privacy.DiagnosticsChoices
import io.github.mstfmert.tezgah.data.privacy.DiagnosticsConsent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Firebase is set up by app/google-services.json, which isn't in the repository. A build without it
 * has no Firebase app, and every Firebase call in Tezgah checks this first.
 */
object FirebaseSetup {
    fun isConfigured(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()
}

/**
 * Analytics and Crashlytics, switched on and off by the person's choice in [DiagnosticsConsent].
 * Both start disabled in the manifest, so nothing is sent before the choice is read; advertising
 * storage and the advertising ID are never used.
 */
@Singleton
class Diagnostics @Inject constructor(
    @ApplicationContext private val context: Context,
    private val consent: DiagnosticsConsent,
    private val scope: CoroutineScope,
) {
    private val configured by lazy { FirebaseSetup.isConfigured(context) }
    private var applied: DiagnosticsChoices? = null

    fun start() {
        if (!configured) return
        scope.launch { consent.choices.collect(::apply) }
    }

    /** A screen was opened; recorded only when usage statistics are allowed. */
    fun screen(name: String) {
        if (!configured) return
        FirebaseAnalytics.getInstance(context).logEvent(
            FirebaseAnalytics.Event.SCREEN_VIEW,
            bundleOf(FirebaseAnalytics.Param.SCREEN_NAME to name, FirebaseAnalytics.Param.SCREEN_CLASS to name),
        )
    }

    private fun apply(choices: DiagnosticsChoices) {
        val analytics = FirebaseAnalytics.getInstance(context)
        val usage = if (choices.usageStats) ConsentStatus.GRANTED else ConsentStatus.DENIED
        analytics.setConsent(
            mapOf(
                ConsentType.ANALYTICS_STORAGE to usage,
                ConsentType.AD_STORAGE to ConsentStatus.DENIED,
                ConsentType.AD_USER_DATA to ConsentStatus.DENIED,
                ConsentType.AD_PERSONALIZATION to ConsentStatus.DENIED,
            ),
        )
        analytics.setAnalyticsCollectionEnabled(choices.usageStats)
        val crashlytics = FirebaseCrashlytics.getInstance()
        crashlytics.setCrashlyticsCollectionEnabled(choices.crashReports)
        // Withdrawing consent also drops what was gathered but not yet sent.
        if (applied?.usageStats == true && !choices.usageStats) analytics.resetAnalyticsData()
        if (!choices.crashReports) crashlytics.deleteUnsentReports()
        applied = choices
    }
}

@Module
@InstallIn(SingletonComponent::class)
object FirebaseModule {
    @Provides
    @Singleton
    fun diagnosticsConsent(@ApplicationContext context: Context): DiagnosticsConsent = DiagnosticsConsent(
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("diagnostics") },
        available = FirebaseSetup.isConfigured(context),
    )
}
