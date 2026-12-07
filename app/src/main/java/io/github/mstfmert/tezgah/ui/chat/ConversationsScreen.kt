package io.github.mstfmert.tezgah.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.shared.ConversationDto
import io.github.mstfmert.tezgah.ui.components.ErrorState
import io.github.mstfmert.tezgah.ui.components.FullScreenLoading
import io.github.mstfmert.tezgah.ui.components.ListingPhoto
import io.github.mstfmert.tezgah.ui.components.MessageState
import io.github.mstfmert.tezgah.ui.components.relativeTime

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationsScreen(onOpen: (ConversationDto) -> Unit, viewModel: ConversationsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.nav_chats)) }) }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading && state.conversations.isEmpty() -> FullScreenLoading()
                state.error != null && state.conversations.isEmpty() -> ErrorState(state.error!!, onRetry = viewModel::refresh)
                state.conversations.isEmpty() -> MessageState(Icons.Outlined.Forum, stringResource(R.string.no_chats_title), stringResource(R.string.no_chats_body))
                else -> LazyColumn {
                    items(state.conversations, key = { it.id }) { conversation ->
                        ConversationRow(conversation, onClick = { onOpen(conversation) })
                        HorizontalDivider(Modifier.padding(start = 88.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationRow(conversation: ConversationDto, onClick: () -> Unit) {
    val unread = conversation.unreadCount > 0
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            ListingPhoto(conversation.listingPhotoUrl, Modifier.size(56.dp).clip(MaterialTheme.shapes.small))
        },
        overlineContent = { Text(conversation.listingTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        headlineContent = { Text(conversation.otherUserName, fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal) },
        supportingContent = {
            conversation.lastMessage?.let {
                Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal)
            }
        },
        trailingContent = {
            androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.End) {
                conversation.lastMessageAt?.let { Text(relativeTime(it), style = MaterialTheme.typography.labelSmall) }
                if (unread) Badge(Modifier.padding(top = 4.dp)) { Text("${conversation.unreadCount}") }
            }
        },
    )
}
