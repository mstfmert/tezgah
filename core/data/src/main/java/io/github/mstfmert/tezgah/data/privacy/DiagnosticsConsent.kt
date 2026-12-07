package io.github.mstfmert.tezgah.data.privacy

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What the person on this device agreed to share to help improve the app. Both start off. */
data class DiagnosticsChoices(
    /** Anonymous usage statistics (which screens are used), through Firebase Analytics. */
    val usageStats: Boolean = false,
    /** Crash reports with the device model and the app's state at the crash, through Crashlytics. */
    val crashReports: Boolean = false,
    /** The person has answered the one-time question, so it isn't asked again. */
    val answered: Boolean = false,
)

/**
 * Consent for analytics and crash reports, kept on the device: it is about this device's data, not
 * the account's, and holds for guests too. Under KVKK and the GDPR this needs an explicit, separate
 * yes that can be withdrawn at any time, so nothing is collected until the person turns it on.
 */
class DiagnosticsConsent(
    private val dataStore: DataStore<Preferences>,
    /** False when the build has no analytics or crash reporting at all; then there is nothing to ask. */
    val available: Boolean = true,
) {
    private val usageKey = booleanPreferencesKey("usage_stats")
    private val crashKey = booleanPreferencesKey("crash_reports")
    private val answeredKey = booleanPreferencesKey("answered")

    val choices: Flow<DiagnosticsChoices> = dataStore.data
        .map { prefs -> DiagnosticsChoices(prefs[usageKey] == true, prefs[crashKey] == true, prefs[answeredKey] == true) }
        .catch { emit(DiagnosticsChoices()) }
        .distinctUntilChanged()

    /** The answer to the one-time question: one choice for both. */
    suspend fun answer(allow: Boolean) = update(usageStats = allow, crashReports = allow)

    suspend fun update(usageStats: Boolean? = null, crashReports: Boolean? = null) {
        dataStore.edit { prefs ->
            usageStats?.let { prefs[usageKey] = it }
            crashReports?.let { prefs[crashKey] = it }
            prefs[answeredKey] = true
        }
    }
}
