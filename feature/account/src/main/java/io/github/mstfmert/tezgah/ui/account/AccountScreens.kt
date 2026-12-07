package io.github.mstfmert.tezgah.ui.account

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.PhoneNumbers
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.auth.PhoneCodeForm
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.BackTopBar
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.GroupCard
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.SectionHeader
import io.github.mstfmert.tezgah.ui.components.SettingsRow
import io.github.mstfmert.tezgah.ui.components.SwitchRow
import io.github.mstfmert.tezgah.ui.components.Tag
import io.github.mstfmert.tezgah.ui.components.VerifiedMark
import io.github.mstfmert.tezgah.ui.components.relativeTime
import io.github.mstfmert.tezgah.ui.components.serverUrl
import io.github.mstfmert.tezgah.ui.theme.Spacing

/** Account, privacy and data: everything KVKK gives the user a right to, in one place. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: AccountViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var removingPhone by rememberSaveable { mutableStateOf(false) }

    val saveExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val json = state.export
        if (uri != null && json != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } }.isSuccess
            viewModel.exportHandled(ok)
        } else {
            viewModel.exportHandled(false)
        }
    }
    LaunchedEffect(state.export) { if (state.export != null) saveExport.launch("tezgah-data.json") }
    LaunchedEffect(Unit) { viewModel.messages.collect { snackbar.showSnackbar(resources.getString(it)) } }

    Scaffold(
        modifier = modifier,
        topBar = { BackTopBar(stringResource(R.string.privacy_and_data), onBack) },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val me = state.me
        when {
            me == null && state.error != null -> ErrorState(state.error!!, onRetry = viewModel::load, modifier = Modifier.padding(padding))

            me == null -> FullScreenLoading(Modifier.padding(padding))

            else -> Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
                SectionHeader(stringResource(R.string.account))
                GroupCard {
                    SettingsRow(Icons.Outlined.Badge, stringResource(R.string.display_name), { renaming = true }, subtitle = me.displayName)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsRow(Icons.Outlined.Lock, stringResource(R.string.email), {}, subtitle = me.email + " · " + stringResource(R.string.email_private), trailing = {})
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val phone = me.phone
                    SettingsRow(
                        Icons.Outlined.Smartphone,
                        stringResource(R.string.phone_number),
                        { if (phone == null) viewModel.editPhone(true) else removingPhone = true },
                        subtitle = if (phone == null) stringResource(R.string.phone_add_hint) else PhoneNumbers.mask(phone) + " · " + stringResource(R.string.phone_verified),
                        trailing = if (phone == null) null else ({ VerifiedMark() }),
                    )
                }

                Spacer(Modifier.height(Spacing.lg))
                SectionHeader(stringResource(R.string.privacy))
                GroupCard {
                    SwitchRow(
                        Icons.Outlined.Campaign,
                        stringResource(R.string.marketing_messages),
                        checked = me.marketingConsent,
                        onCheckedChange = viewModel::setMarketing,
                        subtitle = stringResource(R.string.marketing_messages_hint),
                    )
                    diagnostics?.let { choices ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SwitchRow(
                            Icons.Outlined.Insights,
                            stringResource(R.string.usage_stats),
                            checked = choices.usageStats,
                            onCheckedChange = viewModel::setUsageStats,
                            subtitle = stringResource(R.string.usage_stats_hint),
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SwitchRow(
                            Icons.Outlined.BugReport,
                            stringResource(R.string.crash_reports),
                            checked = choices.crashReports,
                            onCheckedChange = viewModel::setCrashReports,
                            subtitle = stringResource(R.string.crash_reports_hint),
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsRow(Icons.Outlined.Description, stringResource(R.string.read_privacy_notice), {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, serverUrl("/legal/privacy").toUri())) }
                    })
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SettingsRow(
                        Icons.Outlined.Download,
                        stringResource(R.string.download_my_data),
                        viewModel::prepareExport,
                        subtitle = stringResource(R.string.download_my_data_hint),
                    )
                }

                Spacer(Modifier.height(Spacing.lg))
                GroupCard {
                    SettingsRow(Icons.Outlined.DeleteForever, stringResource(R.string.delete_account), { deleting = true }, destructive = true)
                }
                Text(
                    stringResource(R.string.delete_account_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.sm),
                )
                Spacer(Modifier.height(Spacing.xl))
            }
        }
    }

    if (state.editingPhone) {
        val phoneState by viewModel.phone.state.collectAsStateWithLifecycle()
        ModalBottomSheet(onDismissRequest = { viewModel.editPhone(false) }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.padding(horizontal = Spacing.screen).padding(bottom = Spacing.xl)) {
                Text(stringResource(R.string.phone_verify_title), style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(Spacing.xs))
                Text(stringResource(R.string.phone_verify_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Spacing.lg))
                PhoneCodeForm(phoneState, viewModel.phone, R.string.verify)
            }
        }
    }

    if (removingPhone) {
        AlertDialog(
            onDismissRequest = { removingPhone = false },
            title = { Text(stringResource(R.string.phone_remove_title)) },
            text = { Text(stringResource(R.string.phone_remove_body)) },
            confirmButton = {
                TextButton(onClick = {
                    removingPhone = false
                    viewModel.removePhone()
                }) { Text(stringResource(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { removingPhone = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (renaming) {
        var name by rememberSaveable { mutableStateOf(state.me?.displayName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.display_name)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(Rules.NAME_MAX) },
                    singleLine = true,
                    supportingText = { Text(stringResource(R.string.display_name_hint)) },
                    shape = MaterialTheme.shapes.small,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renaming = false
                    viewModel.rename(name)
                }, enabled = name.trim().length >= Rules.NAME_MIN) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (deleting) {
        var password by rememberSaveable { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { deleting = false },
            icon = { androidx.compose.material3.Icon(Icons.Outlined.DeleteForever, contentDescription = null) },
            title = { Text(stringResource(R.string.delete_account_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.delete_account_body))
                    Spacer(Modifier.height(Spacing.md))
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(stringResource(R.string.password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = MaterialTheme.shapes.small,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    viewModel.delete(password)
                }, enabled = password.isNotEmpty()) {
                    Text(stringResource(R.string.delete_forever), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
fun SessionsScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: SessionsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(modifier = modifier, topBar = { BackTopBar(stringResource(R.string.sessions), onBack) }) { padding ->
        val sessions = state.sessions
        when {
            sessions == null && state.error != null -> ErrorState(state.error!!, onRetry = viewModel::load, modifier = Modifier.padding(padding))

            sessions == null -> FullScreenLoading(Modifier.padding(padding))

            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                item {
                    Text(
                        stringResource(R.string.sessions_hint_long),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.sm),
                    )
                }
                items(sessions, key = { it.id }) { session ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Icon(Icons.Outlined.PhoneAndroid, contentDescription = null)
                        Spacer(Modifier.width(Spacing.lg))
                        Column(Modifier.weight(1f)) {
                            Text(session.deviceName, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.last_active, relativeTime(session.lastUsedAt)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (session.current) {
                            Tag(stringResource(R.string.this_device), container = MaterialTheme.colorScheme.tertiaryContainer, content = MaterialTheme.colorScheme.onTertiaryContainer)
                        } else {
                            TextButton(onClick = { viewModel.revoke(session.id) }) { Text(stringResource(R.string.end_session)) }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(start = 64.dp))
                }
                item {
                    Spacer(Modifier.height(Spacing.xl))
                    PrimaryButton(
                        stringResource(R.string.sign_out_everywhere),
                        onClick = viewModel::signOutEverywhere,
                        loading = state.busy,
                        modifier = Modifier.padding(horizontal = Spacing.screen),
                    )
                }
            }
        }
    }
}

@Composable
fun BlockedUsersScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: BlockedUsersViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(modifier = modifier, topBar = { BackTopBar(stringResource(R.string.blocked_users), onBack) }) { padding ->
        val users = state.users
        when {
            users == null && state.error != null -> ErrorState(state.error!!, onRetry = viewModel::load, modifier = Modifier.padding(padding))

            users == null -> FullScreenLoading(Modifier.padding(padding))

            users.isEmpty() -> MessageState(
                Icons.Outlined.Block,
                stringResource(R.string.no_blocked_title),
                body = stringResource(R.string.no_blocked_body),
                modifier = Modifier.padding(padding),
            )

            else -> LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                items(users, key = { it.id }) { user ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(user.displayName)
                        Spacer(Modifier.width(Spacing.lg))
                        Text(user.displayName, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { viewModel.unblock(user.id) }) { Text(stringResource(R.string.unblock)) }
                    }
                }
            }
        }
    }
}
