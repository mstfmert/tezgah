package io.github.mstfmert.tezgah.firebase

import android.content.Context
import android.util.Log
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.notify.DeepLinks
import io.github.mstfmert.tezgah.notify.Notifications
import io.github.mstfmert.tezgah.play.awaitOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tells the server where to push new-message alerts for the signed-in session. The server ties the
 * token to the session, so signing out (which ends the session) stops the alerts on this device.
 */
@Singleton
class PushRegistration @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: TezgahApi,
    private val auth: AuthRepository,
) {
    /** Registers [token], or the current one when null. Does nothing for guests or without Firebase. */
    suspend fun register(token: String? = null) {
        if (!FirebaseSetup.isConfigured(context) || auth.session.first() == null) return
        val current = token ?: FirebaseMessaging.getInstance().token.awaitOrNull() ?: return
        try {
            api.registerPushToken(current)
        } catch (e: IOException) {
            // Offline: the next start or the next token change registers it.
            Log.i(TAG, "Push token not registered: ${e.message}")
        } catch (e: ApiError) {
            Log.w(TAG, "Push token refused: ${e.code}")
        }
    }

    private companion object {
        const val TAG = "PushRegistration"
    }
}

/**
 * Receives Firebase Cloud Messaging events. While the app is in the background, Android shows the
 * server's notification itself and a tap opens [io.github.mstfmert.tezgah.MainActivity] with the
 * message data, which turns it into a chat link. While the app is open, the message arrives here.
 */
@AndroidEntryPoint
class TezgahMessagingService : FirebaseMessagingService() {
    @Inject
    lateinit var registration: PushRegistration

    @Inject
    lateinit var scope: CoroutineScope

    override fun onNewToken(token: String) {
        scope.launch { registration.register(token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val conversationId = DeepLinks.conversationFromPush(message.data[DeepLinks.PUSH_TYPE], message.data[DeepLinks.PUSH_CONVERSATION]) ?: return
        val notification = message.notification ?: return
        Notifications.showChatMessage(this, conversationId, notification.title.orEmpty(), notification.body.orEmpty())
    }
}
