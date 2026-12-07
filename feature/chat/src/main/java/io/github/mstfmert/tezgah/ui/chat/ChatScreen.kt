package io.github.mstfmert.tezgah.ui.chat

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.MessageKind
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.OfferStatus
import io.github.mstfmert.tezgah.shared.SafetyFlag
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.ConfirmDialog
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ReportSheet
import io.github.mstfmert.tezgah.ui.components.Tag
import io.github.mstfmert.tezgah.ui.components.VerifiedMark
import io.github.mstfmert.tezgah.ui.components.imageUrl
import io.github.mstfmert.tezgah.ui.components.severity
import io.github.mstfmert.tezgah.ui.components.text
import io.github.mstfmert.tezgah.ui.components.warning
import io.github.mstfmert.tezgah.ui.theme.Spacing
import java.text.DateFormat
import java.util.Date

private sealed interface ChatItem {
    val key: String

    data class Sent(val message: MessageDto) : ChatItem {
        override val key get() = message.id
    }

    data class Pending(val message: PendingMessage) : ChatItem {
        override val key get() = "pending-" + message.clientId
    }
}

@Composable
fun ChatScreen(
    currentUserId: String,
    onBack: () -> Unit,
    onOpenListing: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    SideEffect { viewModel.currentUserId = currentUserId }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    var menuOpen by remember { mutableStateOf(false) }
    var reportingUser by rememberSaveable { mutableStateOf(false) }
    var reportingMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmBlock by rememberSaveable { mutableStateOf(false) }
    var offering by rememberSaveable { mutableStateOf(viewModel.openOfferOnStart) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }
    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is ChatEventUi.Message -> snackbar.showSnackbar(resources.getString(event.text))
            }
        }
    }
    LaunchedEffect(state.error) { state.error?.let { if (state.conversation != null) snackbar.showSnackbar(resources.getString(it)) } }

    val conversation = state.conversation
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
            // Header
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                if (conversation != null) {
                    Avatar(conversation.otherUser.displayName, size = 36.dp)
                    Spacer(Modifier.width(Spacing.md))
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            conversation.otherUser.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (conversation.otherUser.phoneVerified) {
                            Spacer(Modifier.width(Spacing.xs))
                            VerifiedMark(Modifier.size(18.dp))
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.report_user)) },
                                leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
                                onClick = {
                                    menuOpen = false
                                    reportingUser = true
                                },
                            )
                            if (conversation.blockedByMe) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.unblock)) },
                                    leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        viewModel.unblock()
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.block_user), color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = { Icon(Icons.Outlined.Block, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                    onClick = {
                                        menuOpen = false
                                        confirmBlock = true
                                    },
                                )
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            if (conversation != null) {
                ListingStrip(conversation, onClick = { onOpenListing(conversation.listingId) })
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when {
                conversation == null && state.loading -> FullScreenLoading(Modifier.weight(1f))

                conversation == null -> ErrorState(state.error ?: R.string.error_generic, onRetry = viewModel::load, modifier = Modifier.weight(1f))

                else -> {
                    Messages(
                        state = state,
                        currentUserId = currentUserId,
                        onLoadOlder = viewModel::loadOlder,
                        onRetry = viewModel::retry,
                        onDiscard = viewModel::discard,
                        onReport = { reportingMessage = it.id },
                        onAnswerOffer = viewModel::answerOffer,
                        modifier = Modifier.weight(1f),
                    )
                    if (state.blocked) {
                        BlockedBar(conversation, onUnblock = viewModel::unblock)
                    } else {
                        ChatActions(
                            canOffer = state.canOffer,
                            quickReplies = state.showQuickReplies && state.draft.isEmpty(),
                            onOffer = { offering = true },
                            onQuickReply = viewModel::useQuickReply,
                        )
                        InputBar(state.draft, state.canSend, viewModel::setDraft, viewModel::send)
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
    }

    state.confirmFlags?.let { flags ->
        val top = flags.minByOrNull { it.severity }
        AlertDialog(
            onDismissRequest = viewModel::cancelSend,
            icon = { Icon(Icons.Outlined.Shield, contentDescription = null) },
            title = { Text(stringResource(R.string.confirm_send_title)) },
            text = { Text(stringResource(if (top == SafetyFlag.CONTACT_INFO) R.string.confirm_send_contact else R.string.confirm_send_bank)) },
            confirmButton = { TextButton(onClick = viewModel::confirmSend) { Text(stringResource(R.string.send_anyway)) } },
            dismissButton = { TextButton(onClick = viewModel::cancelSend) { Text(stringResource(R.string.edit_message)) } },
        )
    }
    if (offering && conversation != null && state.canOffer) {
        OfferSheet(
            listingPriceKurus = conversation.listingPriceKurus,
            busy = state.offerBusy,
            onDismiss = { offering = false },
            onSubmit = { amount -> viewModel.makeOffer(amount) { offering = false } },
        )
    }
    if (confirmBlock && conversation != null) {
        ConfirmDialog(
            title = stringResource(R.string.block_user_title, conversation.otherUser.displayName),
            text = stringResource(R.string.block_user_body),
            confirm = stringResource(R.string.block),
            onConfirm = {
                confirmBlock = false
                viewModel.block()
            },
            onDismiss = { confirmBlock = false },
        )
    }
    if (reportingUser) {
        ReportSheet(
            title = stringResource(R.string.report_user),
            onDismiss = { reportingUser = false },
            onSubmit = { reason, details ->
                reportingUser = false
                viewModel.reportUser(reason, details)
            },
        )
    }
    reportingMessage?.let { id ->
        ReportSheet(
            title = stringResource(R.string.report_message),
            onDismiss = { reportingMessage = null },
            onSubmit = { reason, details ->
                reportingMessage = null
                viewModel.reportMessage(id, reason, details)
            },
        )
    }
}

@Composable
private fun ListingStrip(conversation: ConversationDto, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.a11y_open_listing), role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.screen, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = imageUrl(conversation.listingPhotoUrl),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(44.dp).clip(MaterialTheme.shapes.extraSmall).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        )
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Text(conversation.listingTitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(Money.format(conversation.listingPriceKurus), style = MaterialTheme.typography.titleSmall)
        }
        when (conversation.listingStatus) {
            ListingStatus.SOLD -> Tag(stringResource(R.string.sold))
            ListingStatus.REMOVED -> Tag(stringResource(R.string.removed))
            ListingStatus.UNDER_REVIEW -> Tag(stringResource(R.string.under_review))
            ListingStatus.RESERVED -> Tag(stringResource(R.string.reserved))
            ListingStatus.ACTIVE -> if (conversation.isSeller) Tag(stringResource(R.string.your_listing))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Messages(
    state: ChatUiState,
    currentUserId: String,
    onLoadOlder: () -> Unit,
    onRetry: (PendingMessage) -> Unit,
    onDiscard: (PendingMessage) -> Unit,
    onReport: (MessageDto) -> Unit,
    onAnswerOffer: (offerId: String, accept: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val offers = remember(state.messages) { state.offers }
    // Newest at the bottom: a reversed list keeps the view pinned there as messages arrive.
    val items = remember(state.messages, state.pending) {
        (state.messages.map { ChatItem.Sent(it) } + state.pending.map { ChatItem.Pending(it) }).asReversed()
    }
    val list = rememberLazyListState()
    // Keyed on the items: the check must see the current list size, not the one from the first frame.
    val nearTop by remember(items) { derivedStateOf { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= items.size - 5 } == true } }
    val currentOnLoadOlder by rememberUpdatedState(onLoadOlder)
    LaunchedEffect(nearTop) { if (nearTop) currentOnLoadOlder() }
    LaunchedEffect(items.firstOrNull()?.key) { if (list.firstVisibleItemIndex <= 2) list.animateScrollToItem(0) }

    LazyColumn(
        state = list,
        reverseLayout = true,
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = modifier.fillMaxWidth().testTag("messages"),
    ) {
        items(items, key = { it.key }) { item ->
            when (item) {
                is ChatItem.Pending -> Bubble(
                    text = item.message.text,
                    mine = true,
                    footer = if (item.message.failed) stringResource(R.string.not_sent) else stringResource(R.string.sending),
                    failed = item.message.failed,
                    onClick = if (item.message.failed) ({ onRetry(item.message) }) else null,
                    onLongClick = if (item.message.failed) ({ onDiscard(item.message) }) else null,
                )

                is ChatItem.Sent -> {
                    val message = item.message
                    if (message.kind == MessageKind.SYSTEM) {
                        SystemMessage(message)
                    } else if (message.kind == MessageKind.OFFER) {
                        val mine = message.senderId == currentUserId
                        val time = remember(message.sentAt) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.sentAt)) }
                        val conversation = state.conversation
                        OfferBubble(
                            offer = message,
                            mine = mine,
                            status = offers[message.id] ?: OfferStatus.PENDING,
                            listingPriceKurus = conversation?.listingPriceKurus ?: 0,
                            canAnswer = conversation?.isSeller == true && !state.blocked,
                            busy = state.offerBusy,
                            footer = time,
                            onAnswer = { accept -> onAnswerOffer(message.id, accept) },
                        )
                    } else {
                        val mine = message.senderId == currentUserId
                        val time = remember(message.sentAt) { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.sentAt)) }
                        Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.fillMaxWidth()) {
                            // The receiver sees a warning the sender can't remove, so a scam message can't look clean.
                            val flag = if (!mine) message.safety.minByOrNull { it.severity } else null
                            if (flag != null) FlagWarning(flag)
                            Bubble(
                                text = message.text,
                                mine = mine,
                                footer = time + if (mine && message.seq <= state.otherReadUpTo) " · " + stringResource(R.string.seen) else "",
                                onLongClick = if (!mine) ({ onReport(message) }) else null,
                            )
                        }
                    }
                }
            }
        }
        if (state.loadingOlder) {
            item(key = "older") {
                Box(Modifier.fillMaxWidth().padding(Spacing.md), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(
    text: String,
    mine: Boolean,
    footer: String,
    failed: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val shape = if (mine) RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp) else RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)
    Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.fillMaxWidth()) {
        Surface(
            color = when {
                failed -> MaterialTheme.colorScheme.errorContainer
                mine -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.surfaceContainerHigh
            },
            contentColor = when {
                failed -> MaterialTheme.colorScheme.onErrorContainer
                mine -> MaterialTheme.colorScheme.onPrimary
                else -> MaterialTheme.colorScheme.onSurface
            },
            shape = shape,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .clip(shape)
                .combinedClickable(enabled = onClick != null || onLongClick != null, onClick = { onClick?.invoke() }, onLongClick = onLongClick),
        ) {
            // Numbers are never tappable; links open only after a warning that shows where they really go.
            LinkedText(text, MaterialTheme.typography.bodyLarge, LocalContentColor.current, Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
        }
        Text(
            footer,
            style = MaterialTheme.typography.labelSmall,
            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
        )
    }
}

@Composable
private fun FlagWarning(flag: SafetyFlag) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.widthIn(max = 300.dp).padding(bottom = Spacing.xs),
    ) {
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.WarningAmber, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(Spacing.sm))
            Text(stringResource(flag.warning), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SystemMessage(message: MessageDto) {
    val code = message.systemCode ?: return
    Box(Modifier.fillMaxWidth().padding(vertical = Spacing.sm), contentAlignment = Alignment.Center) {
        Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            Row(Modifier.padding(Spacing.md)) {
                Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(Spacing.sm))
                Column {
                    Text(stringResource(R.string.from_tezgah), style = MaterialTheme.typography.labelMedium)
                    val amount = message.amountKurus
                    Text(
                        if (amount != null) stringResource(code.text, Money.format(amount)) else stringResource(code.text),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun InputBar(draft: String, canSend: Boolean, onChange: (String) -> Unit, onSend: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.Bottom,
    ) {
        TextField(
            value = draft,
            onValueChange = onChange,
            placeholder = { Text(stringResource(R.string.message_hint)) },
            maxLines = 5,
            shape = RoundedCornerShape(24.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.weight(1f).testTag("message_input"),
        )
        Spacer(Modifier.width(Spacing.sm))
        IconButton(
            onClick = onSend,
            enabled = canSend,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
            ),
            modifier = Modifier.size(52.dp).testTag("send"),
        ) {
            Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = stringResource(R.string.send))
        }
    }
}

@Composable
private fun BlockedBar(conversation: ConversationDto, onUnblock: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null)
            Spacer(Modifier.width(Spacing.md))
            Text(
                stringResource(if (conversation.blockedByMe) R.string.you_blocked else R.string.chat_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (conversation.blockedByMe) {
                OutlinedButton(onClick = onUnblock) { Text(stringResource(R.string.unblock)) }
            }
        }
    }
}
