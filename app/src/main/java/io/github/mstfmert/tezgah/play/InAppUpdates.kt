package io.github.mstfmert.tezgah.play

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.google.android.play.core.ktx.AppUpdateResult
import com.google.android.play.core.ktx.clientVersionStalenessDays
import com.google.android.play.core.ktx.requestAppUpdateInfo
import com.google.android.play.core.ktx.requestUpdateFlow
import io.github.mstfmert.tezgah.core.ui.R
import kotlinx.coroutines.flow.catch

/** Days an update may wait before the app offers it in the background. */
private const val STALE_DAYS = 2

/** Google Play's in-app updates. Every call quietly does nothing when the app didn't come from Play. */
class InAppUpdates(private val manager: com.google.android.play.core.appupdate.AppUpdateManager) {
    val results = manager.requestUpdateFlow().catch { }

    suspend fun available(): AppUpdateInfo? = runCatching { manager.requestAppUpdateInfo() }.getOrNull()
        ?.takeIf { it.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE }

    fun start(info: AppUpdateInfo, type: Int, launcher: ActivityResultLauncher<IntentSenderRequest>): Boolean =
        info.isUpdateTypeAllowed(type) && manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.defaultOptions(type))
}

@Composable
fun rememberInAppUpdates(): InAppUpdates {
    val context = LocalContext.current
    return remember(context) { InAppUpdates(AppUpdateManagerFactory.create(context)) }
}

@Composable
fun rememberUpdateLauncher(): ActivityResultLauncher<IntentSenderRequest> =
    rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {}

/**
 * Downloads a waiting update in the background once it is a couple of days old, then offers a
 * restart in a snackbar. Nothing interrupts what the person is doing.
 */
@Composable
fun FlexibleUpdates(snackbar: SnackbarHostState) {
    val updates = rememberInAppUpdates()
    val launcher = rememberUpdateLauncher()
    val message = stringResource(R.string.update_downloaded)
    val action = stringResource(R.string.update_restart)
    LaunchedEffect(updates) {
        var offered = false
        updates.results.collect { result ->
            when (result) {
                is AppUpdateResult.Available -> if (!offered && (result.updateInfo.clientVersionStalenessDays ?: 0) >= STALE_DAYS) {
                    offered = true
                    updates.start(result.updateInfo, AppUpdateType.FLEXIBLE, launcher)
                }

                is AppUpdateResult.Downloaded -> {
                    val answer = snackbar.showSnackbar(message, actionLabel = action, duration = SnackbarDuration.Indefinite)
                    if (answer == SnackbarResult.ActionPerformed) result.completeUpdate()
                }

                else -> Unit
            }
        }
    }
}
