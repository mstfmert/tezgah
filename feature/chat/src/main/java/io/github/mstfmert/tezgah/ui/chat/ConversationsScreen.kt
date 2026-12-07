package io.github.mstfmert.tezgah.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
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
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.SystemMessageCode
import io.github.mstfmert.tezgah.ui.components.Avatar
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.ScreenTitle
import io.github.mstfmert.tezgah.ui.components.imageUrl
import io.github.mstfmert.tezgah.ui.components.relativeTime
import io.github.mstfmert.tezgah.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(onOpen: (String) -> Unit, modifier: Modifier = Modifier, viewModel: ConversationsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onResume() }

    Column(modifier.fillMaxSize().statusBarsPadding()) {
        ScreenTitle(stringResource(R.string.nav_chats))
        val list = state.conversations
        when {
            list == null && state.error != null -> ErrorState(state.error!!, onRetry = { viewModel.load() })

            list == null -> FullScreenLoading()

            list.isEmpty() -> MessageState(
                Icons.Outlined.ChatBubbleOutline,
                stringResource(R.string.no_chats_title),
                body = stringResource(R.string.no_chats_body),
            )

            else -> PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = { viewModel.load() }) {
                LazyColumn(Modifier.fillMaxSize()) {
                    items(list, key = { it.id }) { conversation ->
                        ConversationRow(conversation, onClick = { onOpen(conversation.id) })
                        HorizontalDivider(Modifier.padding(start = 92.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(conversation: ConversationDto, onClick: () -> Unit) {
    val unread = conversation.unreadCount > 0
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            AsyncImage(
                model = imageUrl(conversation.listingPhotoUrl),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.size(56.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Avatar(
                conversation.otherUser.displayName,
                size = 24.dp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(0.dp),
            )
        }
        Spacer(Modifier.width(Spacing.md))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    conversation.otherUser.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                conversation.lastMessageAt?.let {
                    Text(
                        relativeTime(it),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (unread) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                buildString {
                    append(conversation.listingTitle)
                    append(" · ")
                    append(Money.format(conversation.listingPriceKurus))
                    if (conversation.listingStatus == ListingStatus.SOLD) append(" · ").append("✓")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        conversation.blockedByMe || conversation.blockedMe -> stringResource(R.string.chat_unavailable)

                        conversation.lastAmountKurus != null -> {
                            val amount = Money.format(conversation.lastAmountKurus!!)
                            when (conversation.lastSystemCode) {
                                SystemMessageCode.OFFER_ACCEPTED -> stringResource(R.string.preview_offer_accepted, amount)
                                SystemMessageCode.OFFER_DECLINED -> stringResource(R.string.preview_offer_declined, amount)
                                else -> stringResource(R.string.preview_offer, amount)
                            }
                        }

                        else -> conversation.lastMessage ?: stringResource(R.string.no_messages_yet)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (unread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (unread) {
                    Spacer(Modifier.width(Spacing.sm))
                    Box(
                        Modifier.size(22.dp).background(MaterialTheme.colorScheme.secondary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            if (conversation.unreadCount > 9) "9+" else "${conversation.unreadCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondary,
                        )
                    }
                }
            }
        }
    }
}
