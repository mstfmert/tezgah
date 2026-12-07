package io.github.mstfmert.tezgah.data.repository

import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.data.session.Session
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.RegisterRequest
import kotlinx.coroutines.flow.Flow

class AuthRepository(
    private val api: TezgahApi,
    private val store: SessionStore,
    /** Runs whenever the signed-in user changes, so one user's cached data never shows to another. */
    private val onUserChange: suspend () -> Unit = {},
) {
    val session: Flow<Session?> = store.session

    suspend fun login(email: String, password: String) = save(api.login(LoginRequest(email.trim(), password)))

    suspend fun register(email: String, password: String, name: String) =
        save(api.register(RegisterRequest(email.trim(), password, name.trim())))

    suspend fun signOut() {
        store.clear()
        onUserChange()
    }

    private suspend fun save(response: AuthResponse) {
        // A 401 clears the session without calling signOut, so caches are also reset on every sign-in.
        onUserChange()
        store.save(Session(response.token, response.user.id, response.user.displayName))
    }
}
