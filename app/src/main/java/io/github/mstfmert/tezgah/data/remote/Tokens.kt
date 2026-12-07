package io.github.mstfmert.tezgah.data.remote

import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.shared.AuthTokens
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the short-lived access token fresh. Refreshes run one at a time: the server rotates refresh
 * tokens and treats a reused one as theft, so two parallel refreshes would sign the user out.
 */
class TokenManager(
    private val store: SessionStore,
    private val refresher: suspend (refreshToken: String) -> AuthTokens,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    /** A usable access token, refreshed first if it is about to expire; null when signed out. */
    suspend fun accessToken(): String? {
        val session = store.current() ?: return null
        if (session.accessExpiresAt - now() > MARGIN_MS) return session.accessToken
        return refresh(session.accessToken)
    }

    /**
     * Gets a new access token after [failedToken] was rejected. If another request already refreshed
     * in the meantime, its token is returned. Null means the session is over and has been cleared.
     */
    suspend fun refresh(failedToken: String?): String? = mutex.withLock {
        val session = store.current() ?: return null
        if (session.accessToken != failedToken && session.accessExpiresAt - now() > MARGIN_MS) return session.accessToken
        try {
            val tokens = refresher(session.refreshToken)
            store.save(session.withTokens(tokens))
            tokens.accessToken
        } catch (e: ApiError) {
            if (e.status == 401) {
                store.clear()
                null
            } else {
                throw e
            }
        }
    }

    private companion object {
        const val MARGIN_MS = 60_000L
    }
}
