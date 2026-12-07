package io.github.mstfmert.tezgah.ui.auth

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.data.repository.AuthRepository
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.RegisterRequest
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.components.messageRes
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val registering: Boolean = false,
    /** Signing in with an SMS code instead of email and password. */
    val phoneMode: Boolean = false,
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val acceptedPrivacy: Boolean = false,
    val marketingConsent: Boolean = false,
    val showErrors: Boolean = false,
    val serverErrors: List<FieldError> = emptyList(),
    val submitting: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val fieldErrors: List<FieldError>
        get() {
            if (!showErrors) return emptyList()
            val local = if (registering) {
                Rules.validate(RegisterRequest(email, password, name, acceptedPrivacy))
            } else {
                buildList {
                    if (email.isBlank()) add(FieldError("email", FieldError.Rule.REQUIRED))
                    if (password.isEmpty()) add(FieldError("password", FieldError.Rule.REQUIRED))
                }
            }
            return (local + serverErrors).distinctBy { it.field }
        }
}

@HiltViewModel
class AuthViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()
    private val _done = Channel<Unit>(Channel.CONFLATED)
    val done: Flow<Unit> = _done.receiveAsFlow()

    /** Sign-in by SMS code, for accounts that confirmed a number. */
    val phone = PhoneCodeFlow(
        scope = viewModelScope,
        send = auth::requestLoginCode,
        confirm = { number, code ->
            auth.phoneLogin(number, code)
            _done.send(Unit)
        },
    )

    fun setPhoneMode(value: Boolean) {
        phone.reset()
        _state.update { it.copy(phoneMode = value, registering = false, showErrors = false, serverErrors = emptyList(), error = null) }
    }

    fun setRegistering(value: Boolean) = _state.update { it.copy(registering = value, phoneMode = false, showErrors = false, serverErrors = emptyList(), error = null) }
    fun setEmail(value: String) = _state.update { it.copy(email = value.take(254), error = null) }
    fun setPassword(value: String) = _state.update { it.copy(password = value.take(Rules.PASSWORD_MAX), error = null) }
    fun setName(value: String) = _state.update { it.copy(name = value.take(Rules.NAME_MAX), error = null) }
    fun setAcceptedPrivacy(value: Boolean) = _state.update { it.copy(acceptedPrivacy = value) }
    fun setMarketingConsent(value: Boolean) = _state.update { it.copy(marketingConsent = value) }

    fun submit() {
        val s = _state.value.copy(showErrors = true, serverErrors = emptyList(), error = null)
        _state.value = s
        if (s.submitting || s.fieldErrors.isNotEmpty()) return
        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            try {
                if (s.registering) {
                    auth.register(s.email, s.password, s.name, s.acceptedPrivacy, s.marketingConsent)
                } else {
                    auth.login(s.email, s.password)
                }
                _done.send(Unit)
            } catch (e: ApiError) {
                _state.update { it.copy(submitting = false, serverErrors = e.fields, error = if (e.fields.isEmpty()) e.messageRes() else null) }
            } catch (e: Exception) {
                _state.update { it.copy(submitting = false, error = e.messageRes()) }
            }
        }
    }
}
