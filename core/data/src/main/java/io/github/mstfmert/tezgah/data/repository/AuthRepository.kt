package io.github.mstfmert.tezgah.data.repository

import io.github.mstfmert.tezgah.data.remote.TezgahApi
import io.github.mstfmert.tezgah.data.session.Session
import io.github.mstfmert.tezgah.data.session.SessionStore
import io.github.mstfmert.tezgah.shared.AuthResponse
import io.github.mstfmert.tezgah.shared.LoginRequest
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.PhoneCodeSent
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.SessionDto
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import kotlinx.coroutines.flow.Flow

class AuthRepository(
    private val api: TezgahApi,
    private val store: SessionStore,
    /** Runs whenever the signed-in user changes, so one user's cached data never shows to another. */
    private val onUserChange: suspend () -> Unit = {},
) {
    val session: Flow<Session?> = store.session

    suspend fun login(email: String, password: String) = save(api.login(LoginRequest(email.trim(), password)))

    suspend fun register(email: String, password: String, name: String, acceptedPrivacyNotice: Boolean, marketingConsent: Boolean) =
        save(api.register(RegisterRequest(email.trim(), password, name.trim(), acceptedPrivacyNotice, marketingConsent)))

    /** Revokes this device's session on the server too; signs out locally even when offline. */
    suspend fun signOut() {
        runCatching { api.logout() }
        clearLocal()
    }

    suspend fun signOutEverywhere() {
        api.logoutAll()
        clearLocal()
    }

    suspend fun me(): MeDto = api.me()

    suspend fun requestPhoneCode(phone: String): PhoneCodeSent = api.requestPhoneCode(phone)

    suspend fun confirmPhone(phone: String, code: String): MeDto = api.confirmPhone(phone, code)

    suspend fun removePhone(): MeDto = api.removePhone()

    suspend fun requestLoginCode(phone: String): PhoneCodeSent = api.requestLoginCode(phone)

    suspend fun phoneLogin(phone: String, code: String) = save(api.phoneLogin(phone, code))

    suspend fun updateMe(request: UpdateMeRequest): MeDto = api.updateMe(request).also { me ->
        store.current()?.let { store.save(it.copy(displayName = me.displayName)) }
    }

    suspend fun sessions(): List<SessionDto> = api.sessions()

    suspend fun revokeSession(id: String) = api.revokeSession(id)

    /** KVKK data copy as JSON text. */
    suspend fun exportData(): String = api.exportData()

    /** Deletes the account for good after the password is confirmed. */
    suspend fun deleteAccount(password: String) {
        api.deleteAccount(password)
        clearLocal()
    }

    private suspend fun clearLocal() {
        store.clear()
        onUserChange()
    }

    private suspend fun save(response: AuthResponse) {
        onUserChange()
        store.save(
            Session(
                userId = response.user.id,
                displayName = response.user.displayName,
                accessToken = response.tokens.accessToken,
                refreshToken = response.tokens.refreshToken,
                accessExpiresAt = response.tokens.accessExpiresAt,
            ),
        )
    }
}
