package io.github.mstfmert.tezgah.data.privacy

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DiagnosticsConsentTest {
    /** DataStore's file storage can't replace its file on Windows, so the tests keep it in memory. */
    private class MemoryDataStore : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(data.value).also { data.value = it }
    }

    private val consent = DiagnosticsConsent(MemoryDataStore())

    @Test
    fun `nothing is shared until the person says yes`() = runTest {
        assertThat(consent.choices.first()).isEqualTo(DiagnosticsChoices(usageStats = false, crashReports = false, answered = false))
    }

    @Test
    fun `the one-time answer covers both, and each can be changed on its own later`() = runTest {
        consent.answer(allow = true)
        assertThat(consent.choices.first()).isEqualTo(DiagnosticsChoices(usageStats = true, crashReports = true, answered = true))

        consent.update(usageStats = false)
        assertThat(consent.choices.first()).isEqualTo(DiagnosticsChoices(usageStats = false, crashReports = true, answered = true))
    }

    @Test
    fun `declining is remembered so the question isn't asked again`() = runTest {
        consent.answer(allow = false)

        assertThat(consent.choices.first()).isEqualTo(DiagnosticsChoices(usageStats = false, crashReports = false, answered = true))
    }
}
