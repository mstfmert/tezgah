package io.github.mstfmert.tezgah.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.ui.theme.Spacing

/** A section heading with an optional action on the right ("See all"). */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
        action?.invoke()
    }
}

/**
 * A titled horizontal row of square listing cards. Shelf cards never fly into the listing page: the same
 * listing may also be in the grid below, and only one element per key can take part in a transition.
 */
@Composable
fun ListingShelf(
    title: String,
    items: List<ListingDto>,
    onOpen: (String) -> Unit,
    toggleFavorite: (ListingDto) -> (() -> Unit)?,
    modifier: Modifier = Modifier,
    onSeeAll: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(end = Spacing.lg),
    /** Replaces "See all" with another action on the right, such as "Clear". */
    action: (@Composable () -> Unit)? = null,
) {
    Column(modifier) {
        SectionTitle(title, Modifier.padding(contentPadding.startOnly())) {
            if (action != null) {
                action()
            } else if (onSeeAll != null) {
                TextButton(onClick = onSeeAll) {
                    Text(stringResource(R.string.see_all))
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Outlined.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
        if (onSeeAll == null && action == null) Spacer(Modifier.padding(top = Spacing.sm))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.md), contentPadding = contentPadding) {
            items(items, key = { it.id }) { listing ->
                ListingCard(
                    listing = listing,
                    onClick = { onOpen(listing.id) },
                    onToggleFavorite = toggleFavorite(listing),
                    aspect = 1f,
                    shared = false,
                    modifier = Modifier.width(158.dp),
                )
            }
        }
    }
}

private fun PaddingValues.startOnly(): PaddingValues =
    PaddingValues(start = calculateLeftPadding(androidx.compose.ui.unit.LayoutDirection.Ltr))
