package io.github.mstfmert.tezgah.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.shared.SavedSearchDto
import io.github.mstfmert.tezgah.shared.listingQueryOf
import io.github.mstfmert.tezgah.ui.components.SectionTitle
import io.github.mstfmert.tezgah.ui.theme.Spacing

/** The home page's saved searches: one card each, with how many listings arrived since last time. */
@Composable
internal fun SavedSearchesSection(
    searches: List<SavedSearchDto>,
    catalog: CatalogDto,
    onOpen: (SavedSearchDto) -> Unit,
    onDelete: (SavedSearchDto) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SectionTitle(stringResource(R.string.saved_searches), Modifier.padding(bottom = Spacing.sm))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), contentPadding = PaddingValues(end = Spacing.lg)) {
            items(searches, key = { it.id }) { search -> SavedSearchCard(search, catalog, { onOpen(search) }, { onDelete(search) }) }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SavedSearchCard(search: SavedSearchDto, catalog: CatalogDto, onOpen: () -> Unit, onDelete: () -> Unit) {
    val query = remember(search.parameters) { listingQueryOf(search.parameters) }
    val (title, subtitle) = describe(query, catalog)
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    Box {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .widthIn(min = 150.dp, max = 220.dp)
                .combinedClickable(onClick = onOpen, onLongClick = { menu = true })
                .testTag("saved_search"),
        ) {
            Row(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bookmark, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Spacing.sm))
                Column(Modifier.weight(1f, fill = false)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotEmpty()) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (search.newCount > 0) {
                    Spacer(Modifier.width(Spacing.sm))
                    NewBadge(search.newCount)
                }
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.delete_saved_search)) },
                leadingIcon = { Icon(Icons.Outlined.BookmarkRemove, contentDescription = null) },
                onClick = {
                    menu = false
                    onDelete()
                },
            )
        }
    }
}

@Composable
private fun NewBadge(count: Int) {
    Surface(color = MaterialTheme.colorScheme.secondary, contentColor = MaterialTheme.colorScheme.onSecondary, shape = RoundedCornerShape(50)) {
        Text(
            if (count >= Rules.SAVED_SEARCH_NEW_CAP) stringResource(R.string.saved_search_new_many, count) else stringResource(R.string.saved_search_new, count),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** A short name for a search: its words or category first, then everything else that narrows it. */
@Composable
private fun describe(query: ListingQuery, catalog: CatalogDto): Pair<String, String> {
    val filters = query.activeFilters(catalog)
    val categoryFilter = filters.firstOrNull { it is ActiveFilter.Category || it is ActiveFilter.Subcategory }
    val title = when {
        query.text.isNotBlank() -> "“${query.text.trim()}”"
        categoryFilter != null -> categoryFilter.text(catalog, query)
        else -> stringResource(R.string.all_listings)
    }
    val rest = filters.filter { query.text.isNotBlank() || it != categoryFilter }.map { it.text(catalog, query) }
    return title to rest.filter { it.isNotBlank() }.joinToString(" · ")
}

/** "Save search" under the search bar while searching; shows as saved when this exact search is. */
@Composable
internal fun SaveSearchButton(saved: SavedSearchDto?, onSave: () -> Unit, onUnsave: (SavedSearchDto) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { if (saved == null) onSave() else onUnsave(saved) }, modifier = Modifier.testTag("save_search")) {
            Icon(
                if (saved == null) Icons.Outlined.BookmarkAdd else Icons.Outlined.Bookmark,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (saved == null) R.string.save_search else R.string.search_is_saved))
        }
    }
}
