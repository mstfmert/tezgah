package io.github.mstfmert.tezgah.ui.components

import android.graphics.Bitmap
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.core.Money
import io.github.mstfmert.tezgah.shared.ListingDto
import io.github.mstfmert.tezgah.shared.ListingStatus
import io.github.mstfmert.tezgah.shared.PhotoDto
import io.github.mstfmert.tezgah.shared.ThumbHash
import io.github.mstfmert.tezgah.ui.theme.Spacing
import io.github.mstfmert.tezgah.ui.theme.TezgahType

@Composable
fun ListingCard(
    listing: ListingDto,
    onClick: () -> Unit,
    onToggleFavorite: (() -> Unit)?,
    modifier: Modifier = Modifier,
    uploading: Boolean = false,
) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(bottom = Spacing.sm),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 5f).clip(MaterialTheme.shapes.medium)) {
            ListingPhoto(listing.photos.firstOrNull(), Modifier.fillMaxSize(), thumbnail = true)
            when {
                listing.status == ListingStatus.SOLD -> Tag(
                    stringResource(R.string.sold),
                    Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                    container = MaterialTheme.colorScheme.inverseSurface,
                    content = MaterialTheme.colorScheme.inverseOnSurface,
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
            }
            if (onToggleFavorite != null) {
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(36.dp)
                        .background(Color.White.copy(alpha = 0.92f), CircleShape),
                ) {
                    Icon(
                        if (listing.isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = stringResource(if (listing.isFavorite) R.string.remove_favorite else R.string.add_favorite),
                        tint = if (listing.isFavorite) MaterialTheme.colorScheme.secondary else Color(0xFF16171B),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Text(
            Money.format(listing.priceKurus),
            style = TezgahType.extra.price,
            modifier = Modifier.padding(top = Spacing.sm, start = 2.dp, end = 2.dp),
        )
        Text(
            listing.title,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Text(
            listOf(listing.district, listing.city).filter { it.isNotBlank() }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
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
