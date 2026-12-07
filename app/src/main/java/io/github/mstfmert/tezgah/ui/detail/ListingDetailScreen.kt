package io.github.mstfmert.tezgah.ui.detail

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.core.Money
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ListingPhoto
import io.github.mstfmert.tezgah.ui.components.NoteCard
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.ReportSheet
import io.github.mstfmert.tezgah.ui.components.Tag
import io.github.mstfmert.tezgah.ui.components.display
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.relativeTime
import io.github.mstfmert.tezgah.ui.theme.Spacing
import io.github.mstfmert.tezgah.ui.theme.TezgahType
import java.text.DateFormat
import java.util.Date

@Composable
fun ListingDetailScreen(
    currentUserId: String?,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onOpenSeller: (id: String, name: String) -> Unit,
    onSignIn: () -> Unit,
    viewModel: ListingDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is DetailEvent.OpenChat -> onOpenChat(event.conversationId)
                DetailEvent.Deleted -> onBack()
                is DetailEvent.Message -> snackbar.showSnackbar(context.getString(event.text))
            }
        }
    }

    val listing = state.listing
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (listing != null) {
                DetailBottomBar(
                    listing = listing,
                    isOwner = listing.seller.id == currentUserId,
                    busy = state.busy,
                    onFavorite = { if (currentUserId == null) onSignIn() else viewModel.toggleFavorite() },
                    onMessage = { if (currentUserId == null) onSignIn() else viewModel.messageSeller() },
                    onMarkSold = viewModel::markSold,
                    onReactivate = viewModel::reactivate,
                )
            }
        },
    ) { padding ->
        when {
            listing != null -> DetailContent(
                listing = listing,
                catalog = catalog,
                isOwner = listing.seller.id == currentUserId,
                signedIn = currentUserId != null,
                uploading = state.uploading,
                contentPadding = padding,
                onBack = onBack,
                onOpenSeller = { onOpenSeller(listing.seller.id, listing.seller.displayName) },
                onChangePrice = viewModel::changePrice,
                onDelete = viewModel::delete,
                onReport = viewModel::report,
                onBlock = viewModel::blockSeller,
                onSignIn = onSignIn,
            )
            state.loading -> FullScreenLoading()
            else -> Box(Modifier.statusBarsPadding()) {
                ErrorState(state.error ?: R.string.error_generic, onRetry = viewModel::load)
                RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onBack, Modifier.padding(Spacing.sm))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailContent(
    listing: ListingDto,
    catalog: CatalogDto,
    isOwner: Boolean,
    signedIn: Boolean,
    uploading: Boolean,
    contentPadding: androidx.compose.foundation.layout.PaddingValues,
    onBack: () -> Unit,
    onOpenSeller: () -> Unit,
    onChangePrice: (Long) -> Unit,
    onDelete: () -> Unit,
    onReport: (io.github.mstfmert.tezgah.shared.ReportReason, String) -> Unit,
    onBlock: () -> Unit,
    onSignIn: () -> Unit,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    var reporting by rememberSaveable { mutableStateOf(false) }
    var editingPrice by rememberSaveable { mutableStateOf(false) }
    var viewerPage by rememberSaveable { mutableStateOf<Int?>(null) }
    val category = catalog.category(listing.categoryId)

    Box(Modifier.fillMaxSize().padding(bottom = contentPadding.calculateBottomPadding())) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            PhotoPager(listing.photos, onOpen = { viewerPage = it })

            Column(Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.lg)) {
                if (listing.status == ListingStatus.UNDER_REVIEW) {
                    NoteCard(
                        Icons.Outlined.ErrorOutline,
                        stringResource(R.string.under_review),
                        stringResource(R.string.under_review_body),
                        container = MaterialTheme.colorScheme.errorContainer,
                        content = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Spacer(Modifier.height(Spacing.lg))
                }
                if (isOwner && uploading) {
                    Tag(stringResource(R.string.uploading_photos), icon = Icons.Outlined.CloudUpload)
                    Spacer(Modifier.height(Spacing.md))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Money.format(listing.priceKurus), style = TezgahType.extra.priceLarge, modifier = Modifier.weight(1f))
                    if (listing.status == ListingStatus.SOLD) {
                        Tag(
                            stringResource(R.string.sold),
                            container = MaterialTheme.colorScheme.inverseSurface,
                            content = MaterialTheme.colorScheme.inverseOnSurface,
                        )
                    } else if (listing.negotiable) {
                        Tag(
                            stringResource(R.string.negotiable),
                            container = MaterialTheme.colorScheme.tertiaryContainer,
                            content = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.xs))
                Text(listing.title, style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(Spacing.sm))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(4.dp))
                    Text(
                        listOf(listing.district, listing.city).filter { it.isNotBlank() }.joinToString(", ") +
                            " · " + relativeTime(listing.createdAt),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Tag(stringResource(listing.condition.label))
                    category?.let { Tag(it.label()) }
                    if (listing.favoriteCount > 0) {
                        Tag(stringResource(R.string.favorite_count, listing.favoriteCount), icon = Icons.Outlined.FavoriteBorder)
                    }
                }

                val attributes = listing.attributes.mapNotNull { (key, value) ->
                    catalog.attribute(key)?.let { it to value }
                }
                if (attributes.isNotEmpty()) {
                    Spacer(Modifier.height(Spacing.xl))
                    Text(stringResource(R.string.details), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Spacing.sm))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
                    ) {
                        Column {
                            attributes.forEachIndexed { index, (attribute, value) ->
                                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                                    Text(attribute.label(), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                                    Text(attribute.display(value), style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(Spacing.xl))
                Text(stringResource(R.string.description), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Spacing.sm))
                Text(listing.description, style = MaterialTheme.typography.bodyLarge)

                Spacer(Modifier.height(Spacing.xl))
                SellerCard(listing, onOpenSeller)

                if (!isOwner) {
                    Spacer(Modifier.height(Spacing.lg))
                    NoteCard(Icons.Outlined.Shield, stringResource(R.string.safety_title), stringResource(R.string.safety_body))
                }
                Spacer(Modifier.height(Spacing.xl))
            }
        }

        // Floating round buttons over the photo, like a premium store page.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(Spacing.sm)) {
            RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onBack)
            Spacer(Modifier.weight(1f))
            RoundIcon(Icons.Outlined.Share, stringResource(R.string.share), {
                val text = context.getString(R.string.share_text, listing.title, Money.format(listing.priceKurus))
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            })
            Spacer(Modifier.width(Spacing.sm))
            Box {
                RoundIcon(Icons.Outlined.MoreVert, stringResource(R.string.more), { menuOpen = true })
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (isOwner) {
                        if (listing.status == ListingStatus.ACTIVE) {
                            MenuItem(Icons.Outlined.Edit, stringResource(R.string.change_price)) { menuOpen = false; editingPrice = true }
                        }
                        MenuItem(Icons.Outlined.DeleteOutline, stringResource(R.string.delete_listing), destructive = true) {
                            menuOpen = false; confirmDelete = true
                        }
                    } else {
                        MenuItem(Icons.Outlined.Flag, stringResource(R.string.report_listing)) {
                            menuOpen = false
                            if (signedIn) reporting = true else onSignIn()
                        }
                        MenuItem(Icons.Outlined.Block, stringResource(R.string.block_user), destructive = true) {
                            menuOpen = false
                            if (signedIn) confirmBlock = true else onSignIn()
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = stringResource(R.string.delete_listing),
            text = stringResource(R.string.delete_listing_confirm),
            confirm = stringResource(R.string.delete),
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false },
        )
    }
    if (confirmBlock) {
        ConfirmDialog(
            title = stringResource(R.string.block_user_title, listing.seller.displayName),
            text = stringResource(R.string.block_user_body),
            confirm = stringResource(R.string.block),
            onConfirm = { confirmBlock = false; onBlock() },
            onDismiss = { confirmBlock = false },
        )
    }
    if (reporting) {
        ReportSheet(
            title = stringResource(R.string.report_listing),
            onDismiss = { reporting = false },
            onSubmit = { reason, details -> reporting = false; onReport(reason, details) },
        )
    }
    if (editingPrice) {
        PriceDialog(initialKurus = listing.priceKurus, onDismiss = { editingPrice = false }, onSave = { editingPrice = false; onChangePrice(it) })
    }
    viewerPage?.let { page ->
        PhotoViewer(listing.photos, page, onDismiss = { viewerPage = null })
    }
}

@Composable
private fun PhotoPager(photos: List<PhotoDto>, onOpen: (Int) -> Unit) {
    val pager = rememberPagerState { photos.size.coerceAtLeast(1) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            ListingPhoto(
                photos.getOrNull(page),
                Modifier.fillMaxSize().clickable(enabled = photos.isNotEmpty(), role = Role.Image) { onOpen(page) },
            )
        }
        if (photos.size > 1) {
            Tag(
                stringResource(R.string.photo_count, pager.currentPage + 1, photos.size),
                Modifier.align(Alignment.BottomEnd).padding(Spacing.md),
                container = Color.Black.copy(alpha = 0.55f),
                content = Color.White,
            )
        }
    }
}

@Composable
private fun PhotoViewer(photos: List<PhotoDto>, start: Int, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            val pager = rememberPagerState(initialPage = start) { photos.size }
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                ListingPhoto(photos[page], Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.statusBarsPadding().padding(Spacing.sm)) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close), tint = Color.White)
            }
            if (photos.size > 1) {
                Text(
                    "${pager.currentPage + 1} / ${photos.size}",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(Spacing.lg),
                )
            }
        }
    }
}

@Composable
private fun SellerCard(listing: ListingDto, onClick: () -> Unit) {
    val since = remember(listing.seller.memberSince) {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(listing.seller.memberSince))
    }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Row(Modifier.padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Avatar(listing.seller.displayName, size = 48.dp)
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(listing.seller.displayName, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.member_since, since),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = stringResource(R.string.seller_listings))
        }
    }
}

@Composable
private fun DetailBottomBar(
    listing: ListingDto,
    isOwner: Boolean,
    busy: Boolean,
    onFavorite: () -> Unit,
    onMessage: () -> Unit,
    onMarkSold: () -> Unit,
    onReactivate: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isOwner) {
                when (listing.status) {
                    ListingStatus.ACTIVE -> PrimaryButton(stringResource(R.string.mark_sold), onMarkSold, loading = busy, icon = Icons.Outlined.Sell)
                    ListingStatus.SOLD -> PrimaryButton(stringResource(R.string.relist), onReactivate, loading = busy, icon = Icons.Outlined.Refresh)
                    else -> Text(stringResource(R.string.under_review_body), style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                OutlinedButton(onClick = onFavorite, shape = CircleShape, modifier = Modifier.size(56.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                    Icon(
                        if (listing.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(if (listing.isFavorite) R.string.remove_favorite else R.string.add_favorite),
                        tint = if (listing.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Spacer(Modifier.width(Spacing.md))
                PrimaryButton(
                    text = stringResource(if (listing.status == ListingStatus.ACTIVE) R.string.send_message else R.string.no_longer_available),
                    onClick = onMessage,
                    enabled = listing.status == ListingStatus.ACTIVE,
                    loading = busy,
                    icon = Icons.Outlined.ChatBubbleOutline,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(
        onClick = onClick,
        modifier = modifier.size(44.dp).background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f), CircleShape),
    ) {
        Icon(icon, contentDescription = description, tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun MenuItem(icon: ImageVector, text: String, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(text, color = color) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = color) },
        onClick = onClick,
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun PriceDialog(initialKurus: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var text by rememberSaveable { mutableStateOf((initialKurus / 100).toString()) }
    val kurus = Money.parseLira(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_price)) },
        text = {
            Column {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(12) },
                    label = { Text(stringResource(R.string.price)) },
                    suffix = { Text("₺") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = MaterialTheme.shapes.small,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(stringResource(R.string.change_price_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { kurus?.let(onSave) }, enabled = kurus != null && kurus != initialKurus) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
