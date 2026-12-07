package io.github.mstfmert.tezgah.notify

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import io.github.mstfmert.tezgah.MainActivity
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.domain.SavedSearchAlert
import io.github.mstfmert.tezgah.core.ui.R as UiR

object Notifications {
    const val CHANNEL_SAVED_SEARCHES = "saved_searches"
    const val CHANNEL_MESSAGES = "messages"
    private const val ID_SAVED_SEARCHES = 1

    /** Channels exist from the first launch, so people can tune each kind in system settings. */
    fun createChannels(context: Context) {
        NotificationManagerCompat.from(context).createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(CHANNEL_SAVED_SEARCHES, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(context.getString(UiR.string.channel_saved_searches))
                    .setDescription(context.getString(UiR.string.channel_saved_searches_description))
                    .build(),
                NotificationChannelCompat.Builder(CHANNEL_MESSAGES, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(context.getString(UiR.string.channel_messages))
                    .setDescription(context.getString(UiR.string.channel_messages_description))
                    .build(),
            ),
        )
    }

    fun showSavedSearchAlert(context: Context, alert: SavedSearchAlert) {
        val resources = context.resources
        val text = alert.singleSearchText
            ?.let { resources.getQuantityString(UiR.plurals.notify_saved_search_one, alert.newListings, alert.newListings, it) }
            ?: resources.getQuantityString(UiR.plurals.notify_saved_searches, alert.newListings, alert.newListings)
        val notification = NotificationCompat.Builder(context, CHANNEL_SAVED_SEARCHES)
            .setSmallIcon(R.drawable.ic_stat_tezgah)
            .setContentTitle(context.getString(UiR.string.notify_saved_search_title))
            .setContentText(text)
            .setContentIntent(open(context, DeepLinks.HOME))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .build()
        // Android 13+ asks first; before that, the switch in system settings is the only gate.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        NotificationManagerCompat.from(context).notify(ID_SAVED_SEARCHES, notification)
    }

    /** Opens a screen of the app; the link is handled by the navigation graph (see [DeepLinks]). */
    fun open(context: Context, link: String): PendingIntent = PendingIntent.getActivity(
        context,
        link.hashCode(),
        Intent(Intent.ACTION_VIEW, link.toUri(), context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}
