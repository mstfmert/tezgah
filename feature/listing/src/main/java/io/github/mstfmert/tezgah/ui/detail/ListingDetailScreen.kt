package io.github.mstfmert.tezgah.ui.detail

import android.content.Intent
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sell
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Shield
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.data.WebLinks
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.ConfirmDialog
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ListingPhoto
import io.github.mstfmert.tezgah.ui.components.ListingShelf
import io.github.mstfmert.tezgah.ui.components.LocalInAppReview
import io.github.mstfmert.tezgah.ui.components.NoteCard
import io.github.mstfmert.tezgah.ui.components.PhoneVerifiedBadge
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.ReportSheet
import io.github.mstfmert.tezgah.ui.components.SecondaryButton
import io.github.mstfmert.tezgah.ui.components.SpecSheet
import io.github.mstfmert.tezgah.ui.components.Tag
import io.github.mstfmert.tezgah.ui.components.display
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.relativeTime
import io.github.mstfmert.tezgah.ui.components.sharedPhoto
import io.github.mstfmert.tezgah.ui.theme.Spacing
import io.github.mstfmert.tezgah.ui.theme.TezgahType
import java.text.DateFormat
import java.util.Date

@Composable
fun ListingDetailScreen(
    currentUserId: String?,
    onBack: () -> Unit,
    onOpenChat: (conversationId: String, offer: Boolean) -> Unit,
    onOpenSeller: (id: String, name: String) -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenListing: (String) -> Unit = {},
    viewModel: ListingDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current

    val currentOnOpenChat by rememberUpdatedState(onOpenChat)
    val currentOnBack by rememberUpdatedState(onBack)
    val review = LocalInAppReview.current
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is DetailEvent.OpenChat -> currentOnOpenChat(event.conversationId, event.offer)
                DetailEvent.Deleted -> currentOnBack()
                DetailEvent.Sold -> review.request()
                is DetailEvent.Message -> snackbar.showSnackbar(resources.getString(event.text))
            }
        }
    }

    val listing = state.listing
    // Remembered on this device for the home page's "Recently viewed"; your own listings are left out.
    LaunchedEffect(listing?.id, currentUserId) { listing?.let { if (it.seller.id != currentUserId) viewModel.recordView(it) } }
    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (listing != null) {
                DetailBottomBar(
                    listing = listing,
                    isOwner = listing.seller.id == currentUserId,
                    busy = state.busy,
                    onFavorite = { if (currentUserId == null) onSignIn() else viewModel.toggleFavorite() },
                    onMessage = { if (currentUserId == null) onSignIn() else viewModel.messageSeller() },
                    onOffer = { if (currentUserId == null) onSignIn() else viewModel.messageSeller(offer = true) },
                    onMarkSoldClick = viewModel::markSold,
                    onReactivate = viewModel::reactivate,
                    onReserve = viewModel::setReserved,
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
                similar = state.similar,
                onOpenListing = onOpenListing,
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
    similar: List<ListingDto>,
    onOpenListing: (String) -> Unit,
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
    val resources = LocalResources.current
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    var reporting by rememberSaveable { mutableStateOf(false) }
    var editingPrice by rememberSaveable { mutableStateOf(false) }
    var viewerPage by rememberSaveable { mutableStateOf<Int?>(null) }
    val category = catalog.category(listing.categoryId)

    val scroll = rememberScrollState()
    // The photo is square, so its height is the screen width.
    var photoHeight by remember { mutableIntStateOf(0) }
    val toolbarHeight = with(LocalDensity.current) { 96.dp.roundToPx() }
    // Derived, so scrolling only recomposes when the toolbar actually flips.
    val pastPhoto by remember(toolbarHeight) { derivedStateOf { photoHeight > 0 && scroll.value > photoHeight - toolbarHeight } }
    val toolbarAlpha by animateFloatAsState(if (pastPhoto) 1f else 0f, label = "toolbar")

    Box(Modifier.fillMaxSize().padding(bottom = contentPadding.calculateBottomPadding()).onSizeChanged { photoHeight = it.width }) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            PhotoPager(listing.id, listing.photos, onOpen = { viewerPage = it })

            // The details sit on a sheet that overlaps the photo slightly, like a card pulled up over it.
            Column(
                Modifier
                    .offset(y = -SheetOverlap)
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .padding(horizontal = Spacing.screen, vertical = Spacing.lg),
            ) {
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
                    } else if (listing.status == ListingStatus.RESERVED) {
                        Tag(
                            stringResource(R.string.reserved),
                            container = MaterialTheme.colorScheme.secondaryContainer,
                            content = MaterialTheme.colorScheme.onSecondaryContainer,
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

                Spacer(Modifier.height(Spacing.xl))
                SpecSheet(catalog, listing.categoryId, listing.attributes)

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
            if (similar.isNotEmpty()) {
                ListingShelf(
                    title = stringResource(R.string.similar_listings),
                    items = similar,
                    onOpen = onOpenListing,
                    toggleFavorite = { null },
                    contentPadding = PaddingValues(horizontal = Spacing.screen),
                    modifier = Modifier.offset(y = -SheetOverlap).padding(bottom = Spacing.xl),
                )
            }
        }

        // Once the photo scrolls away, a plain bar with the title fades in behind the buttons.
        Box(
            Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = toolbarAlpha }
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .height(64.dp + Spacing.sm),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                listing.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 76.dp, end = 136.dp),
            )
        }
        // Floating round buttons over the photo, like a premium store page.
        Row(Modifier.fillMaxWidth().statusBarsPadding().padding(Spacing.sm)) {
            RoundIcon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back), onBack)
            Spacer(Modifier.weight(1f))
            RoundIcon(Icons.Outlined.Share, stringResource(R.string.share), {
                val text = resources.getString(R.string.share_text, listing.title, Money.format(listing.priceKurus), WebLinks.listing(listing.id))
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
            })
            Spacer(Modifier.width(Spacing.sm))
            Box {
                RoundIcon(Icons.Outlined.MoreVert, stringResource(R.string.more), { menuOpen = true })
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (isOwner) {
                        if (listing.status == ListingStatus.ACTIVE || listing.status == ListingStatus.RESERVED) {
                            MenuItem(Icons.Outlined.Edit, stringResource(R.string.change_price)) {
                                menuOpen = false
                                editingPrice = true
                            }
                        }
                        MenuItem(Icons.Outlined.DeleteOutline, stringResource(R.string.delete_listing), destructive = true) {
                            menuOpen = false
                            confirmDelete = true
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
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false },
        )
    }
    if (confirmBlock) {
        ConfirmDialog(
            title = stringResource(R.string.block_user_title, listing.seller.displayName),
            text = stringResource(R.string.block_user_body),
            confirm = stringResource(R.string.block),
            onConfirm = {
                confirmBlock = false
                onBlock()
            },
            onDismiss = { confirmBlock = false },
        )
    }
    if (reporting) {
        ReportSheet(
            title = stringResource(R.string.report_listing),
            onDismiss = { reporting = false },
            onSubmit = { reason, details ->
                reporting = false
                onReport(reason, details)
            },
        )
    }
    if (editingPrice) {
        PriceDialog(initialKurus = listing.priceKurus, onDismiss = { editingPrice = false }, onSave = {
            editingPrice = false
            onChangePrice(it)
        })
    }
    viewerPage?.let { page ->
        PhotoViewer(listing.photos, page, onDismiss = { viewerPage = null })
    }
}

/** How far the details sheet rides up over the photo. */
private val SheetOverlap = 24.dp

@Composable
private fun PhotoPager(listingId: String, photos: List<PhotoDto>, onOpen: (Int) -> Unit) {
    val pager = rememberPagerState { photos.size.coerceAtLeast(1) }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            ListingPhoto(
                photos.getOrNull(page),
                // The cover is the same photo as on the card the listing was opened from, so it flies in from there.
                Modifier
                    .fillMaxSize()
                    .then(if (page == 0) Modifier.sharedPhoto(listingId) else Modifier)
                    .clickable(enabled = photos.isNotEmpty(), role = Role.Image) { onOpen(page) },
            )
        }
        if (photos.size > 1) {
            PageDots(
                count = photos.size,
                current = pager.currentPage,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = SheetOverlap + Spacing.md),
            )
        }
    }
}

/** Small dots over the photo: the current one is a wider pill. */
@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .padding(horizontal = Spacing.sm, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { index ->
            val selected = index == current
            val width by animateDpAsState(if (selected) 16.dp else 6.dp, label = "dot")
            Box(
                Modifier
                    .size(width = width, height = 6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (selected) 1f else 0.6f)),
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
                if (listing.seller.phoneVerified) {
                    Spacer(Modifier.height(Spacing.xs))
                    PhoneVerifiedBadge()
                }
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
    onOffer: () -> Unit,
    onMarkSoldClick: () -> Unit,
    onReactivate: () -> Unit,
    onReserve: (Boolean) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shadowElevation = 8.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isOwner) {
                when (listing.status) {
                    ListingStatus.ACTIVE, ListingStatus.RESERVED -> {
                        val reserved = listing.status == ListingStatus.RESERVED
                        SecondaryButton(
                            stringResource(if (reserved) R.string.release_reservation else R.string.reserve),
                            onClick = { onReserve(!reserved) },
                            enabled = !busy,
                            icon = if (reserved) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(Spacing.md))
                        PrimaryButton(
                            stringResource(R.string.mark_sold),
                            onMarkSoldClick,
                            loading = busy,
                            icon = Icons.Outlined.Sell,
                            modifier = Modifier.weight(1f),
                        )
                    }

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
                // Open to offers: "Make an offer" sits next to messaging, one tap from the price.
                val offers = listing.isAvailable && listing.negotiable
                if (offers) {
                    SecondaryButton(
                        stringResource(R.string.offer_short),
                        onClick = onOffer,
                        enabled = !busy,
                        icon = Icons.Outlined.LocalOffer,
                        modifier = Modifier.weight(1f).testTag("detail_offer"),
                    )
                    Spacer(Modifier.width(Spacing.sm))
                }
                PrimaryButton(
                    text = stringResource(
                        if (!listing.isAvailable) {
                            R.string.no_longer_available
                        } else if (offers) {
                            R.string.message_short
                        } else {
                            R.string.send_message
                        },
                    ),
                    onClick = onMessage,
                    enabled = listing.isAvailable,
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

/** Buyers can still write about a reserved listing: the deal may fall through. */
private val ListingDto.isAvailable get() = status == ListingStatus.ACTIVE || status == ListingStatus.RESERVED
