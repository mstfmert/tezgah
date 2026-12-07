package io.github.mstfmert.tezgah.ui.components

import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.ThumbHash
import io.github.mstfmert.tezgah.ui.theme.Spacing
import io.github.mstfmert.tezgah.ui.theme.TezgahType

/** Card photos keep their own shape within these bounds, so the grid has rhythm without extreme tiles. */
private const val MIN_ASPECT = 0.78f
private const val MAX_ASPECT = 1.2f

/** Width over height for a card photo: the photo's own proportions, clamped. Square when there is none. */
fun ListingDto.cardAspect(): Float = photos.firstOrNull()
    ?.takeIf { it.width > 0 && it.height > 0 }
    ?.let { (it.width.toFloat() / it.height).coerceIn(MIN_ASPECT, MAX_ASPECT) }
    ?: 0.8f

/**
 * A listing in a grid or a rail: the photo carries the card, with the price, title, a short spec line
 * ("iPhone 13 · 128 GB") and where it is underneath.
 *
 * @param aspect photo width over height; null keeps the photo's own shape (see [cardAspect]).
 * @param shared lets the photo fly into the listing page; only one card per listing on screen may use it.
 */
@Composable
fun ListingCard(
    listing: ListingDto,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)?,
    modifier: Modifier = Modifier,
    uploading: Boolean = false,
    aspect: Float? = 0.8f,
    shared: Boolean = true,
    showLocation: Boolean = true,
) {
    val catalog = LocalCatalog.current
    val turkish = isTurkish()
    val specs = remember(listing.categoryId, listing.attributes, catalog, turkish) {
        catalog.highlights(listing.categoryId, listing.attributes, turkish)
    }
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .pressScale(interaction)
            .clip(MaterialTheme.shapes.medium)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(bottom = Spacing.sm)
            .testTag("listing_card"),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspect ?: listing.cardAspect())
                .then(if (shared) Modifier.sharedPhoto(listing.id) else Modifier)
                .clip(MaterialTheme.shapes.medium),
        ) {
            ListingPhoto(listing.photos.firstOrNull(), Modifier.fillMaxSize(), thumbnail = true)
            when {
                listing.status == ListingStatus.SOLD -> Tag(
                    stringResource(R.string.sold),
                    Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                    container = MaterialTheme.colorScheme.inverseSurface,
                    content = MaterialTheme.colorScheme.inverseOnSurface,
                )

                listing.status == ListingStatus.RESERVED -> Tag(
                    stringResource(R.string.reserved),
                    Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                    container = MaterialTheme.colorScheme.secondary,
                    content = MaterialTheme.colorScheme.onSecondary,
                )

                listing.status == ListingStatus.UNDER_REVIEW -> Tag(
                    stringResource(R.string.under_review),
                    Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                )

                uploading -> Tag(
                    stringResource(R.string.uploading_photos_short),
                    Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                    icon = Icons.Outlined.CloudUpload,
                )

                listing.condition == ItemCondition.NEW || listing.condition == ItemCondition.LIKE_NEW -> GlassTag(
                    stringResource(listing.condition.label),
                    Modifier.align(Alignment.BottomStart).padding(Spacing.sm),
                )
            }
            if (onToggleFavorite != null) {
                FavoriteButton(listing.isFavorite, onToggleFavorite, Modifier.align(Alignment.TopEnd))
            }
        }
        Row(Modifier.padding(top = Spacing.sm, start = 2.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(Money.format(listing.priceKurus), style = TezgahType.extra.price, maxLines = 1)
            if (listing.negotiable) {
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.negotiable_short),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                )
            }
        }
        Text(
            listing.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (specs.isNotEmpty()) {
            Text(
                specs.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp),
            )
        }
        if (showLocation) {
            Text(
                listOf(listing.district.ifBlank { listing.city }, relativeTime(listing.createdAt)).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, start = 2.dp, end = 2.dp),
            )
        }
    }
}

/** The heart on a photo: a white disc that pops when tapped, inside a 48 dp touch target. */
@Composable
fun FavoriteButton(favorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier, size: Dp = 34.dp) {
    val scale by animateFloatAsState(if (favorite) 1f else 0.92f, spring(dampingRatio = 0.35f, stiffness = 500f), label = "heart")
    val label = stringResource(if (favorite) R.string.remove_favorite else R.string.add_favorite)
    Box(
        modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onToggle)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .background(Color.White.copy(alpha = 0.94f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (favorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = null,
                tint = if (favorite) MaterialTheme.colorScheme.secondary else Color(0xFF16171B),
                modifier = Modifier.size(size * 0.56f),
            )
        }
    }
}

/** A frosted label over a photo. */
@Composable
fun GlassTag(text: String, modifier: Modifier = Modifier) {
    Surface(color = Color.Black.copy(alpha = 0.42f), contentColor = Color.White, shape = RoundedCornerShape(50), modifier = modifier) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

/** Placeholder card with a moving sheen while the feed loads. */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier, aspect: Float = 0.8f) {
    Column(modifier.padding(bottom = Spacing.sm)) {
        Box(Modifier.fillMaxWidth().aspectRatio(aspect).clip(MaterialTheme.shapes.medium).shimmer())
        Spacer(Modifier.height(Spacing.sm))
        Box(Modifier.width(72.dp).height(14.dp).clip(CircleShape).shimmer())
        Spacer(Modifier.height(6.dp))
        Box(Modifier.fillMaxWidth(0.8f).height(12.dp).clip(CircleShape).shimmer())
    }
}

/**
 * A listing photo. While it loads, the blurred ThumbHash preview stands in, so the grid shows the
 * right colors at once instead of grey boxes.
 */
@Composable
fun ListingPhoto(
    photo: PhotoDto?,
    modifier: Modifier = Modifier,
    thumbnail: Boolean = false,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val preview = rememberThumbHash(photo?.thumbHash)
    val fallback = @Composable {
        if (preview != null) {
            Image(preview, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh))
        }
    }
    if (photo == null) {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Outlined.Image,
                contentDescription = stringResource(R.string.no_photo),
                tint = MaterialTheme.colorScheme.outline,
            )
        }
        return
    }
    SubcomposeAsyncImage(
        model = imageUrl(if (thumbnail) photo.thumbUrl else photo.url),
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
        loading = { fallback() },
        error = { fallback() },
    )
}

@Composable
fun rememberThumbHash(hash: String?): ImageBitmap? = remember(hash) {
    hash?.let { decodeThumbHash(it) }
}

private fun decodeThumbHash(base64: String): ImageBitmap? = runCatching {
    val image = ThumbHash.decode(Base64.decode(base64, Base64.DEFAULT))
    val pixels = IntArray(image.width * image.height) { i ->
        val r = image.rgba[i * 4].toInt() and 0xFF
        val g = image.rgba[i * 4 + 1].toInt() and 0xFF
        val b = image.rgba[i * 4 + 2].toInt() and 0xFF
        val a = image.rgba[i * 4 + 3].toInt() and 0xFF
        (a shl 24) or (r shl 16) or (g shl 8) or b
    }
    Bitmap.createBitmap(pixels, image.width, image.height, Bitmap.Config.ARGB_8888).asImageBitmap()
}.getOrNull()
