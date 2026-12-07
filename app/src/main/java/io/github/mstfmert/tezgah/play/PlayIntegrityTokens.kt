package io.github.mstfmert.tezgah.play

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Task
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.StandardIntegrityManager.PrepareIntegrityTokenRequest
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenProvider
import com.google.android.play.core.integrity.StandardIntegrityManager.StandardIntegrityTokenRequest
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.github.mstfmert.tezgah.BuildConfig
import io.github.mstfmert.tezgah.data.remote.IntegrityTokens
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * Play Integrity standard requests. The token provider is prepared once (it talks to Google Play and
 * can take a few seconds) and then hands out tokens bound to a request hash in a fraction of that.
 * Builds without a Cloud project number (-Ptezgah.cloudProjectNumber) send no token; so does a device
 * without Play, and the server then decides whether that is allowed.
 */
@Singleton
class PlayIntegrityTokens @Inject constructor(@ApplicationContext context: Context) : IntegrityTokens {
    private val manager by lazy { IntegrityManagerFactory.createStandard(context) }
    private val mutex = Mutex()
    private var provider: StandardIntegrityTokenProvider? = null

    override suspend fun token(requestHash: String): String? {
        if (BuildConfig.CLOUD_PROJECT_NUMBER == 0L) return null
        // A prepared provider can go stale; when a request fails, prepare a new one and try once more.
        repeat(ATTEMPTS) {
            val current = provider() ?: return null
            val token = current.request(StandardIntegrityTokenRequest.builder().setRequestHash(requestHash).build()).awaitOrNull()
            if (token != null) return token.token()
            mutex.withLock { if (provider === current) provider = null }
        }
        return null
    }

    private suspend fun provider(): StandardIntegrityTokenProvider? = mutex.withLock {
        provider ?: manager.prepareIntegrityToken(
            PrepareIntegrityTokenRequest.builder().setCloudProjectNumber(BuildConfig.CLOUD_PROJECT_NUMBER).build(),
        ).awaitOrNull().also { provider = it }
    }

    private companion object {
        const val ATTEMPTS = 2
    }
}

/** The task's result, or null when it failed or was cancelled (the reason is logged, not thrown). */
private suspend fun <T> Task<T>.awaitOrNull(): T? = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (!task.isSuccessful) Log.w("PlayIntegrity", "Play Integrity request failed: ${task.exception?.message}")
        continuation.resume(if (task.isSuccessful) task.result else null)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class IntegrityModule {
    @Binds
    abstract fun integrityTokens(tokens: PlayIntegrityTokens): IntegrityTokens
}
