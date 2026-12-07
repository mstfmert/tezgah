package io.github.mstfmert.tezgah.ui.account

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.privacy.DiagnosticsChoices
import io.github.mstfmert.tezgah.data.privacy.DiagnosticsConsent
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.data.repository.SafetyRepository
import io.github.mstfmert.tezgah.shared.MeDto
import io.github.mstfmert.tezgah.shared.SessionDto
import io.github.mstfmert.tezgah.shared.UpdateMeRequest
import io.github.mstfmert.tezgah.shared.UserDto
import io.github.mstfmert.tezgah.ui.auth.PhoneCodeFlow
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AccountUiState(
    val me: MeDto? = null,
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
    /** The KVKK data copy, waiting for the user to pick where to save it. */
    val export: String? = null,
    /** The add-a-number sheet is open. */
    val editingPhone: Boolean = false,
)

@HiltViewModel
class AccountViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val consent: DiagnosticsConsent,
) : ViewModel() {
    private val _state = MutableStateFlow(AccountUiState())
    val state: StateFlow<AccountUiState> = _state.asStateFlow()

    /** Analytics and crash-report choices for this device; null when the build has neither. */
    val diagnostics: StateFlow<DiagnosticsChoices?> = consent.choices
        .map { it.takeIf { consent.available } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setUsageStats(allowed: Boolean) {
        viewModelScope.launch { consent.update(usageStats = allowed) }
    }

    fun setCrashReports(allowed: Boolean) {
        viewModelScope.launch { consent.update(crashReports = allowed) }
    }
    private val _messages = Channel<Int>(Channel.BUFFERED)
    val messages: Flow<Int> = _messages.receiveAsFlow()

    /** Adds a mobile number to the account once the SMS code checks out. */
    val phone = PhoneCodeFlow(
        scope = viewModelScope,
        send = auth::requestPhoneCode,
        confirm = { number, code ->
            val me = auth.confirmPhone(number, code)
            _state.update { it.copy(me = me, editingPhone = false) }
            _messages.send(R.string.phone_verified_done)
        },
    )

    fun editPhone(open: Boolean) {
        if (open) phone.reset()
        _state.update { it.copy(editingPhone = open) }
    }

    fun removePhone() = run(R.string.phone_removed) {
        _state.update { it.copy(me = auth.removePhone()) }
    }

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(me = auth.me(), error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.messageRes()) }
            }
        }
    }

    fun rename(name: String) = run(R.string.saved) {
        _state.update { it.copy(me = auth.updateMe(UpdateMeRequest(displayName = name.trim()))) }
    }

    fun setMarketing(value: Boolean) = run(null) {
        _state.update { it.copy(me = auth.updateMe(UpdateMeRequest(marketingConsent = value))) }
    }

    fun prepareExport() = run(null) {
        _state.update { it.copy(export = auth.exportData()) }
    }

    fun exportHandled(saved: Boolean) {
        _state.update { it.copy(export = null) }
        if (saved) _messages.trySend(R.string.export_saved)
    }

    /** Signs out once the server confirms; the app then returns to the home screen as a guest. */
    fun delete(password: String) = run(null) { auth.deleteAccount(password) }

    private fun run(@StringRes success: Int?, block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                block()
                success?.let { _messages.send(it) }
            } catch (e: Exception) {
                _messages.send(e.messageRes())
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }
}

data class SessionsUiState(val sessions: List<SessionDto>? = null, @StringRes val error: Int? = null, val busy: Boolean = false)

@HiltViewModel
class SessionsViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(SessionsUiState())
    val state: StateFlow<SessionsUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(sessions = auth.sessions(), error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.messageRes()) }
            }
        }
    }

    fun revoke(id: String) {
        viewModelScope.launch {
            try {
                auth.revokeSession(id)
                _state.update { s -> s.copy(sessions = s.sessions?.filterNot { it.id == id }) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.messageRes()) }
            }
        }
    }

    fun signOutEverywhere() {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                auth.signOutEverywhere()
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, error = e.messageRes()) }
            }
        }
    }
}

data class BlockedUiState(val users: List<UserDto>? = null, @StringRes val error: Int? = null)

@HiltViewModel
class BlockedUsersViewModel @Inject constructor(private val safety: SafetyRepository) : ViewModel() {
    private val _state = MutableStateFlow(BlockedUiState())
    val state: StateFlow<BlockedUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            try {
                _state.update { it.copy(users = safety.blocked(), error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.messageRes()) }
            }
        }
    }

    fun unblock(id: String) {
        viewModelScope.launch {
            try {
                safety.unblock(id)
                _state.update { s -> s.copy(users = s.users?.filterNot { it.id == id }) }
            } catch (e: Exception) {
                _state.update { it.copy(error = e.messageRes()) }
            }
        }
    }
}
