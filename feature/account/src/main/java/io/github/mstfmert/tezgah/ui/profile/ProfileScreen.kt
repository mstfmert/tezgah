package io.github.mstfmert.tezgah.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.GroupCard
import io.github.mstfmert.tezgah.ui.components.ListingCard
import io.github.mstfmert.tezgah.ui.components.SectionHeader
import io.github.mstfmert.tezgah.ui.components.SettingsRow
import io.github.mstfmert.tezgah.ui.components.appVersionName
import io.github.mstfmert.tezgah.ui.theme.Spacing

@Composable
fun ProfileScreen(
    onOpenListing: (String) -> Unit,
    onOpenAccount: () -> Unit,
    onOpenSessions: () -> Unit,
    onOpenBlockedUsers: () -> Unit,
    onSell: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uploading by viewModel.uploading.collectAsStateWithLifecycle()
    val name = session?.displayName.orEmpty()
    val listings = state.listings.orEmpty()
    // Listings change on other screens (sold, deleted, edited); reload whenever the tab comes back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.load() }

    Column(modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(Spacing.screen), verticalAlignment = Alignment.CenterVertically) {
            Avatar(name, size = 64.dp)
            Spacer(Modifier.width(Spacing.lg))
            Column {
                Text(name, style = MaterialTheme.typography.headlineSmall)
                // Reserved items are still for sale until they are marked sold.
                val active = listings.count { it.status == ListingStatus.ACTIVE || it.status == ListingStatus.RESERVED }
                val sold = listings.count { it.status == ListingStatus.SOLD }
                Text(
                    stringResource(R.string.profile_stats, active, sold),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionHeader(stringResource(R.string.my_listings))
        when {
            state.listings == null && state.error != null -> Row(Modifier.padding(horizontal = Spacing.screen), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(state.error!!), modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = viewModel::load) { Text(stringResource(R.string.retry)) }
            }

            state.listings != null && listings.isEmpty() -> GroupCard {
                Column(Modifier.fillMaxWidth().padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.no_my_listings), style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(Spacing.md))
                    OutlinedButton(onClick = onSell) { Text(stringResource(R.string.sell_first_item)) }
                }
            }

            else -> LazyRow(
                contentPadding = PaddingValues(horizontal = Spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                items(listings, key = { it.id }) { listing ->
                    ListingCard(
                        listing,
                        onClick = { onOpenListing(listing.id) },
                        onToggleFavorite = null,
                        uploading = listing.id in uploading,
                        aspect = 1f,
                        shared = false,
                        modifier = Modifier.width(158.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(Spacing.lg))
        SectionHeader(stringResource(R.string.settings))
        GroupCard {
            SettingsRow(Icons.Outlined.PrivacyTip, stringResource(R.string.privacy_and_data), onOpenAccount, subtitle = stringResource(R.string.privacy_and_data_hint))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow(Icons.Outlined.Devices, stringResource(R.string.sessions), onOpenSessions, subtitle = stringResource(R.string.sessions_hint))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SettingsRow(Icons.Outlined.Block, stringResource(R.string.blocked_users), onOpenBlockedUsers)
        }
        Spacer(Modifier.height(Spacing.lg))
        GroupCard {
            SettingsRow(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.sign_out), viewModel::signOut, destructive = true)
        }
        Spacer(Modifier.height(Spacing.lg))
        Text(
            "Tezgah ${LocalContext.current.appVersionName}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}
