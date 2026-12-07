package io.github.mstfmert.tezgah.ui.detail

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.core.Money
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ListingPhoto
import io.github.mstfmert.tezgah.ui.components.SectionTitle
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.relativeTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListingDetailScreen(
    currentUserId: Long,
    onBack: () -> Unit,
    onOpenChat: (ConversationDto) -> Unit,
    viewModel: ListingDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is DetailEvent.OpenChat -> onOpenChat(event.conversation)
                DetailEvent.Deleted -> onBack()
                is DetailEvent.Message -> snackbar.showSnackbar(context.getString(event.text))
            }
        }
    }

    val listing = state.listing
    val isOwner = listing?.sellerId == currentUserId

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {},
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    RoundIconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
                actions = {
                    if (listing != null) {
                        RoundIconButton(onClick = {
                            val text = context.getString(R.string.share_text, listing.title, Money.format(listing.priceKurus))
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                        }) { Icon(Icons.Outlined.Share, stringResource(R.string.share)) }
                        if (!isOwner) {
                            RoundIconButton(onClick = viewModel::toggleFavorite) {
                                Icon(
                                    if (listing.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                    stringResource(if (listing.isFavorite) R.string.remove_favorite else R.string.add_favorite),
                                    tint = if (listing.isFavorite) Color(0xFFFF6B5B) else LocalContentColorWhite,
                                )
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (listing != null) {
                Surface(tonalElevation = 3.dp) {
                    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        when {
                            isOwner && listing.status == ListingStatus.ACTIVE -> {
                                OutlinedButton(onClick = { confirmDelete = true }, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.delete)) }
                                Button(onClick = viewModel::markSold, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.mark_sold)) }
                            }
                            isOwner -> OutlinedButton(onClick = { confirmDelete = true }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.delete_listing))
                            }
                            listing.status == ListingStatus.ACTIVE -> Button(onClick = viewModel::messageSeller, enabled = !state.busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(stringResource(R.string.send_message))
                            }
                            else -> Text(stringResource(R.string.sold), Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
        },
    ) { padding ->
        when {
            listing != null -> DetailBody(listing, Modifier.padding(bottom = padding.calculateBottomPadding()))
            state.loading -> FullScreenLoading()
            else -> ErrorState(state.error ?: R.string.error_generic, onRetry = viewModel::load)
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            text = { Text(stringResource(R.string.delete_listing_confirm)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; viewModel.delete() }) { Text(stringResource(R.string.delete)) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private val LocalContentColorWhite = Color.White

@Composable
private fun RoundIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 4.dp).background(Color.Black.copy(alpha = 0.32f), CircleShape),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) { content() }
    }
}

@Composable
private fun DetailBody(listing: ListingDto, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        val photos = listing.photoUrls.ifEmpty { listOf<String?>(null) }
        val pager = rememberPagerState { photos.size }
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page -> ListingPhoto(photos[page], Modifier.fillMaxSize()) }
            if (photos.size > 1) {
                Surface(
                    color = Color.Black.copy(alpha = 0.5f),
                    contentColor = Color.White,
                    shape = CircleShape,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                ) {
                    Text(
                        stringResource(R.string.photo_count, pager.currentPage + 1, photos.size),
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Money.format(listing.priceKurus), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(listing.title, style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "${listing.city} · ${relativeTime(listing.createdAt)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = {}, label = { Text(stringResource(listing.condition.label)) })
                AssistChip(onClick = {}, label = { Text(stringResource(listing.category.label)) })
                if (listing.status == ListingStatus.SOLD) AssistChip(onClick = {}, label = { Text(stringResource(R.string.sold)) })
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.description))
            Text(listing.description, style = MaterialTheme.typography.bodyLarge)

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SectionTitle(stringResource(R.string.seller))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(listing.sellerName, 48.dp)
                Text(listing.sellerName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}
