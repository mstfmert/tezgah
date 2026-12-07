package io.github.mstfmert.tezgah.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.core.Money
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.ListingPhoto
import io.github.mstfmert.tezgah.ui.components.SectionTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(onOpenListing: (Long) -> Unit, viewModel: ProfileViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val name by viewModel.name.collectAsStateWithLifecycle()
    val uploading by viewModel.uploading.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_profile)) },
                actions = {
                    IconButton(onClick = viewModel::signOut) { Icon(Icons.AutoMirrored.Outlined.Logout, stringResource(R.string.sign_out)) }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(name, 64.dp)
                    Text(name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 16.dp))
                }
                SectionTitle(stringResource(R.string.my_listings), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            when {
                state.error != null && state.listings.isEmpty() -> item { ErrorState(state.error!!, onRetry = viewModel::refresh) }
                !state.loading && state.listings.isEmpty() -> item {
                    Text(stringResource(R.string.no_my_listings), Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else -> items(state.listings, key = { it.id }) { listing ->
                    ListItem(
                        modifier = Modifier.clickable { onOpenListing(listing.id) },
                        leadingContent = { ListingPhoto(listing.photoUrls.firstOrNull(), Modifier.size(64.dp).clip(MaterialTheme.shapes.small)) },
                        headlineContent = { Text(listing.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(Money.format(listing.priceKurus))
                                if (listing.id in uploading) {
                                    Text(stringResource(R.string.uploading_photos), style = MaterialTheme.typography.labelSmall)
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                            }
                        },
                        trailingContent = {
                            AssistChip(onClick = {}, label = {
                                Text(stringResource(if (listing.status == ListingStatus.SOLD) R.string.sold else R.string.active))
                            })
                        },
                    )
                }
            }
        }
    }
}
