package io.github.mstfmert.tezgah.ui.auth

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.sp
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.remote.ApiError
import io.github.mstfmert.tezgah.shared.PhoneCodeSent
import io.github.mstfmert.tezgah.shared.PhoneNumbers
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.messageRes
import io.github.mstfmert.tezgah.ui.theme.Spacing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Where a phone code flow stands: typing the number, then typing the code that was sent to it. */
data class PhoneCodeState(
    val phone: String = "",
    val code: String = "",
    /** The normalized number the code went to; null while still on the number step. */
    val sentTo: String? = null,
    val resendAt: Long = 0,
    val busy: Boolean = false,
    val invalidPhone: Boolean = false,
    @StringRes val error: Int? = null,
)

/**
 * The two-step "number, then code" logic, shared by phone sign-in and adding a number to an
 * account. [send] asks the server for a code; [confirm] checks it and finishes the flow.
 */
class PhoneCodeFlow(
    private val scope: CoroutineScope,
    private val send: suspend (String) -> PhoneCodeSent,
    private val confirm: suspend (phone: String, code: String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow(PhoneCodeState())
    val state: StateFlow<PhoneCodeState> = _state.asStateFlow()

    fun setPhone(value: String) = _state.update { it.copy(phone = value.take(20), invalidPhone = false, error = null) }

    fun setCode(value: String) {
        val digits = value.filter { it.isDigit() }.take(Rules.PHONE_CODE_LENGTH)
        _state.update { it.copy(code = digits, error = null) }
        if (digits.length == Rules.PHONE_CODE_LENGTH) submitCode()
    }

    /** Back to the number step, e.g. after a typo in the number. */
    fun changeNumber() = _state.update { it.copy(sentTo = null, code = "", error = null) }

    fun reset() {
        _state.value = PhoneCodeState()
    }

    fun sendCode() {
        val s = _state.value
        if (s.busy) return
        val phone = s.sentTo ?: PhoneNumbers.normalize(s.phone)
        if (phone == null) {
            _state.update { it.copy(invalidPhone = true) }
            return
        }
        _state.update { it.copy(busy = true, error = null) }
        scope.launch {
            try {
                val sent = send(phone)
                _state.update { it.copy(busy = false, sentTo = phone, code = "", resendAt = sent.resendAt.coerceAtMost(now() + 120_000)) }
            } catch (e: Exception) {
                val invalid = e is ApiError && e.fields.any { it.field == "phone" }
                _state.update { it.copy(busy = false, invalidPhone = invalid, error = if (invalid) null else e.messageRes()) }
            }
        }
    }

    fun submitCode() {
        val s = _state.value
        val phone = s.sentTo ?: return
        if (s.busy || s.code.length != Rules.PHONE_CODE_LENGTH) return
        _state.update { it.copy(busy = true, error = null) }
        scope.launch {
            try {
                confirm(phone, s.code)
                _state.update { it.copy(busy = false) }
            } catch (e: Exception) {
                _state.update { it.copy(busy = false, code = "", error = e.messageRes()) }
            }
        }
    }
}

/** Number field, then code field with a resend countdown. */
@Composable
fun PhoneCodeForm(
    state: PhoneCodeState,
    flow: PhoneCodeFlow,
    @StringRes confirmLabel: Int,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        val sentTo = state.sentTo
        if (sentTo == null) {
            OutlinedTextField(
                value = state.phone,
                onValueChange = flow::setPhone,
                label = { Text(stringResource(R.string.phone_number)) },
                placeholder = { Text("05XX XXX XX XX") },
                singleLine = true,
                isError = state.invalidPhone,
                supportingText = { Text(stringResource(if (state.invalidPhone) R.string.phone_invalid else R.string.phone_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { flow.sendCode() }),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.PhoneNumber }.testTag("phone"),
            )
            state.error?.let { ErrorLine(it) }
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(stringResource(R.string.send_code), onClick = flow::sendCode, loading = state.busy, modifier = Modifier.testTag("send_code"))
        } else {
            Text(
                stringResource(R.string.code_sent_to, PhoneNumbers.format(sentTo)),
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(Spacing.md))
            OutlinedTextField(
                value = state.code,
                onValueChange = flow::setCode,
                label = { Text(stringResource(R.string.sms_code)) },
                singleLine = true,
                textStyle = TextStyle(fontSize = 24.sp, letterSpacing = 8.sp),
                supportingText = { Text(stringResource(R.string.sms_code_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { flow.submitCode() }),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.SmsOtpCode }.testTag("sms_code"),
            )
            state.error?.let { ErrorLine(it) }
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(stringResource(confirmLabel), onClick = flow::submitCode, loading = state.busy, enabled = state.code.length == Rules.PHONE_CODE_LENGTH)
            Spacer(Modifier.height(Spacing.sm))
            ResendButton(state.resendAt, onResend = flow::sendCode)
            TextButton(onClick = flow::changeNumber) { Text(stringResource(R.string.change_number)) }
        }
    }
}

@Composable
private fun ResendButton(resendAt: Long, onResend: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(resendAt) {
        while (now < resendAt) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val seconds = ((resendAt - now + 999) / 1000).coerceAtLeast(0)
    TextButton(onClick = onResend, enabled = seconds == 0L) {
        Text(if (seconds > 0) stringResource(R.string.resend_code_in, seconds) else stringResource(R.string.resend_code))
    }
}

@Composable
private fun ErrorLine(@StringRes message: Int, modifier: Modifier = Modifier) {
    // A polite live region: TalkBack reads the error out when it appears.
    Text(
        stringResource(message),
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        modifier = modifier.padding(top = Spacing.xs).semantics { liveRegion = LiveRegionMode.Polite },
    )
}
