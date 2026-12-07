package io.github.mstfmert.tezgah.ui.auth

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.forField
import io.github.mstfmert.tezgah.ui.components.isDebuggableBuild
import io.github.mstfmert.tezgah.ui.components.serverUrl
import io.github.mstfmert.tezgah.ui.components.text
import io.github.mstfmert.tezgah.ui.theme.Spacing

@Composable
fun AuthScreen(onDone: () -> Unit, viewModel: AuthViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val phone by viewModel.phone.state.collectAsStateWithLifecycle()
    val currentOnDone by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) { viewModel.done.collect { currentOnDone() } }
    AuthContent(
        state = state,
        phoneForm = { PhoneCodeForm(phone, viewModel.phone, R.string.sign_in) },
        onPhoneModeChange = viewModel::setPhoneMode,
        onClose = onDone,
        onRegisteringChange = viewModel::setRegistering,
        onEmailChange = viewModel::setEmail,
        onPasswordChange = viewModel::setPassword,
        onNameChange = viewModel::setName,
        onAcceptedPrivacyChange = viewModel::setAcceptedPrivacy,
        onMarketingChange = viewModel::setMarketingConsent,
        onSubmit = viewModel::submit,
    )
}

@Composable
fun AuthContent(
    state: AuthUiState,
    phoneForm: @Composable () -> Unit,
    onPhoneModeChange: (Boolean) -> Unit,
    onClose: () -> Unit,
    onRegisteringChange: (Boolean) -> Unit,
    onEmailChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onNameChange: (String) -> Unit,
    onAcceptedPrivacyChange: (Boolean) -> Unit,
    onMarketingChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var showPassword by rememberSaveable { mutableStateOf(false) }
    val errors = state.fieldErrors

    Box(modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart).padding(Spacing.xs)) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close))
        }
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl, vertical = Spacing.xxl),
        ) {
            Spacer(Modifier.height(Spacing.xl))
            Box(
                Modifier.size(56.dp).background(MaterialTheme.colorScheme.secondary, RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondary)
            }
            Spacer(Modifier.height(Spacing.xl))
            Text(
                stringResource(if (state.registering) R.string.auth_register_title else R.string.auth_login_title),
                style = MaterialTheme.typography.headlineLarge,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Spacing.xl))

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !state.registering,
                    onClick = { onRegisteringChange(false) },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text(stringResource(R.string.sign_in)) }
                SegmentedButton(
                    selected = state.registering,
                    onClick = { onRegisteringChange(true) },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text(stringResource(R.string.create_account)) }
            }
            Spacer(Modifier.height(Spacing.lg))

            if (state.phoneMode) {
                phoneForm()
                Spacer(Modifier.height(Spacing.sm))
                TextButton(onClick = { onPhoneModeChange(false) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.sign_in_with_email))
                }
            } else {
                if (state.registering) {
                    Field(
                        value = state.name,
                        onValueChange = onNameChange,
                        label = R.string.display_name,
                        error = errors.forField("displayName")?.text(),
                        supporting = stringResource(R.string.display_name_hint),
                        keyboard = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier.testTag("name"),
                    )
                }
                Field(
                    value = state.email,
                    onValueChange = onEmailChange,
                    label = R.string.email,
                    error = errors.forField("email")?.text(),
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    modifier = Modifier.testTag("email"),
                )
                OutlinedTextField(
                    value = state.password,
                    onValueChange = onPasswordChange,
                    label = { Text(stringResource(R.string.password)) },
                    singleLine = true,
                    isError = errors.forField("password") != null,
                    supportingText = (errors.forField("password")?.text() ?: if (state.registering) stringResource(R.string.password_hint, 8) else null)
                        ?.let { { Text(it) } },
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = stringResource(if (showPassword) R.string.hide_password else R.string.show_password),
                            )
                        }
                    },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.fillMaxWidth().testTag("password"),
                )

                if (state.registering) {
                    Spacer(Modifier.height(Spacing.sm))
                    ConsentRow(
                        checked = state.acceptedPrivacy,
                        onCheckedChange = onAcceptedPrivacyChange,
                        text = stringResource(R.string.consent_privacy),
                        error = errors.forField("acceptedPrivacyNotice")?.text(),
                    )
                    TextButton(onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, serverUrl("/legal/privacy").toUri())) }
                    }) { Text(stringResource(R.string.read_privacy_notice)) }
                    ConsentRow(
                        checked = state.marketingConsent,
                        onCheckedChange = onMarketingChange,
                        text = stringResource(R.string.consent_marketing),
                    )
                }

                state.error?.let {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(stringResource(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(Spacing.xl))
                PrimaryButton(
                    text = stringResource(if (state.registering) R.string.create_account else R.string.sign_in),
                    onClick = onSubmit,
                    loading = state.submitting,
                    modifier = Modifier.testTag("submit"),
                )
                if (!state.registering) {
                    Spacer(Modifier.height(Spacing.sm))
                    TextButton(onClick = { onPhoneModeChange(true) }, modifier = Modifier.fillMaxWidth().testTag("phone_mode")) {
                        Icon(Icons.Outlined.Smartphone, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.padding(start = Spacing.xs))
                        Text(stringResource(R.string.sign_in_with_phone))
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.padding(start = Spacing.xs))
                Text(
                    stringResource(R.string.auth_privacy_line),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (LocalContext.current.isDebuggableBuild && !state.registering) {
                Spacer(Modifier.height(Spacing.md))
                Text(
                    stringResource(R.string.demo_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    error: String?,
    keyboard: KeyboardOptions,
    modifier: Modifier = Modifier,
    supporting: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        singleLine = true,
        isError = error != null,
        supportingText = (error ?: supporting)?.let { { Text(it) } },
        keyboardOptions = keyboard,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth().padding(bottom = if (error == null && supporting == null) Spacing.sm else 0.dp),
    )
}

@Composable
private fun ConsentRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, text: String, error: String? = null) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
                .padding(vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = checked, onCheckedChange = null)
            Spacer(Modifier.padding(start = Spacing.md))
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 40.dp))
        }
    }
}

/** Shown in tabs that need an account, so guests can browse first and sign up when they want to act. */
@Composable
fun SignInPrompt(@StringRes message: Int, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    MessageState(
        icon = Icons.Outlined.Lock,
        title = stringResource(R.string.prompt_title),
        body = stringResource(message),
        modifier = modifier.systemBarsPadding(),
    ) {
        PrimaryButton(stringResource(R.string.sign_in_or_register), onClick = onSignIn, modifier = Modifier.widthIn(max = 320.dp))
    }
}
