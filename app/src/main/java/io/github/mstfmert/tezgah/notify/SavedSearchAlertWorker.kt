package io.github.mstfmert.tezgah.notify

import android.content.Context
import androidx.core.content.edit
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.data.repository.CatalogRepository
import io.github.mstfmert.tezgah.domain.CheckSavedSearchesUseCase
import io.github.mstfmert.tezgah.firebase.RemoteFlags
import io.github.mstfmert.tezgah.widget.SavedSearchesWidget
import io.github.mstfmert.tezgah.widget.WidgetState
import io.github.mstfmert.tezgah.widget.widgetRows
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import io.github.mstfmert.tezgah.core.ui.R as UiR

/**
 * Looks for new listings in the user's saved searches every few hours and tells them once per batch.
 * Polling keeps this working without push; when push is set up, the server can nudge it sooner.
 */
@HiltWorker
class SavedSearchAlertWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val auth: AuthRepository,
    private val checkSavedSearches: CheckSavedSearchesUseCase,
    private val catalogs: CatalogRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (auth.session.first() == null) {
            SavedSearchesWidget.show(applicationContext, WidgetState.SignedOut)
            return Result.success()
        }
        val prefs = applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val notified = decode(prefs.getString(KEY_NOTIFIED, null))
        val check = try {
            checkSavedSearches(notified)
        } catch (ignored: IOException) {
            return Result.retry()
        } catch (e: ApiError) {
            // Signed out on the server or similar: nothing to do until the next run.
            return if (e.status >= SERVER_ERROR) Result.retry() else Result.success()
        }
        prefs.edit { putString(KEY_NOTIFIED, encode(check.notified)) }
        check.alert?.let { Notifications.showSavedSearchAlert(applicationContext, it) }
        val turkish = applicationContext.resources.configuration.locales[0]?.language == "tr"
        val rows = widgetRows(check.searches, catalogs.catalog.value, turkish, applicationContext.getString(UiR.string.all_listings))
        SavedSearchesWidget.show(applicationContext, WidgetState.Searches(rows, System.currentTimeMillis()))
        return Result.success()
    }

    companion object {
        private const val PREFS = "saved_search_alerts"
        private const val KEY_NOTIFIED = "notified"
        private const val SERVER_ERROR = 500

        // Ids are UUIDs, so a plain "id=count;id=count" list is enough.
        internal fun encode(counts: Map<String, Int>): String = counts.entries.joinToString(";") { "${it.key}=${it.value}" }

        internal fun decode(value: String?): Map<String, Int> = value.orEmpty().split(";").mapNotNull { entry ->
            val (id, count) = entry.split("=").takeIf { it.size == 2 } ?: return@mapNotNull null
            count.toIntOrNull()?.let { id to it }
        }.toMap()

        fun forget(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }
    }
}

/** Runs [SavedSearchAlertWorker] while someone is signed in. */
class SavedSearchAlertScheduler @Inject constructor(
    private val workManager: WorkManager,
    @ApplicationContext private val context: Context,
    private val flags: RemoteFlags,
) {
    fun start() {
        val request = PeriodicWorkRequestBuilder<SavedSearchAlertWorker>(flags.savedSearchCheckHours, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        workManager.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun stop() {
        workManager.cancelUniqueWork(NAME)
        SavedSearchAlertWorker.forget(context)
        SavedSearchesWidget.show(context, WidgetState.SignedOut)
    }

    companion object {
        private const val NAME = "saved-search-alerts"
        private const val REFRESH = "saved-search-refresh"

        /** One check now, outside the schedule: a widget was just placed and needs its data. */
        fun refreshNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<SavedSearchAlertWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(REFRESH, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
