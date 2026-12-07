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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val registering: Boolean = false,
    val email: String = "",
    val password: String = "",
    val name: String = "",
    val fieldErrors: List<FieldError> = emptyList(),
    @StringRes val error: Int? = null,
    val loading: Boolean = false,
)

@HiltViewModel
class AuthViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    fun setRegistering(value: Boolean) = _state.update { it.copy(registering = value, fieldErrors = emptyList(), error = null) }
    fun setEmail(value: String) = _state.update { it.copy(email = value, error = null) }
    fun setPassword(value: String) = _state.update { it.copy(password = value, error = null) }
    fun setName(value: String) = _state.update { it.copy(name = value, error = null) }

    fun submit() {
        val s = _state.value
        if (s.loading) return
        val errors = if (s.registering) {
            Rules.validate(RegisterRequest(s.email, s.password, s.name))
        } else {
            buildList {
                if (s.email.isBlank()) add(FieldError("email", FieldError.Rule.REQUIRED))
                if (s.password.isEmpty()) add(FieldError("password", FieldError.Rule.REQUIRED))
            }
        }
        _state.update { it.copy(fieldErrors = errors, error = null) }
        if (errors.isNotEmpty()) return

        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                if (s.registering) auth.register(s.email, s.password, s.name) else auth.login(s.email, s.password)
                // Success: the session flow switches the app to the main screen.
                _state.update { it.copy(loading = false) }
            } catch (e: ApiError) {
                _state.update { it.copy(loading = false, fieldErrors = e.fields, error = e.messageRes()) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.messageRes()) }
            }
        }
    }
}
