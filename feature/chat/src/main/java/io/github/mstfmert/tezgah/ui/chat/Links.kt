package io.github.mstfmert.tezgah.ui.chat

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.MessageSafety
import io.github.mstfmert.tezgah.ui.theme.Spacing

/**
 * Message text whose web addresses can be tapped, but never open straight away: a warning shows
 * the real address first and reminds that Tezgah never sends payment links. Copy-pasting a link
 * into a browser gets no warning at all, so this is safer than leaving links plain.
 */
@Composable
fun LinkedText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val annotated = remember(text, color) {
        val ranges = MessageSafety.links(text)
        buildAnnotatedString {
            var at = 0
            for (range in ranges) {
                append(text.substring(at, range.first))
                val link = text.substring(range)
                withLink(
                    LinkAnnotation.Clickable(
                        tag = link,
                        styles = TextLinkStyles(SpanStyle(color = color, textDecoration = TextDecoration.Underline)),
                        linkInteractionListener = { pending = link },
                    ),
                ) { append(link) }
                at = range.last + 1
            }
            append(text.substring(at))
        }
    }
    Text(annotated, style = style, modifier = modifier)
    pending?.let { link -> LinkWarning(link, onDismiss = { pending = null }) }
}

@Composable
private fun LinkWarning(link: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val host = remember(link) { MessageSafety.hostOf(link) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.GppMaybe, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        title = { Text(stringResource(R.string.link_warning_title)) },
        text = {
            Column {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    shape = MaterialTheme.shapes.small,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        host,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(Spacing.md),
                    )
                }
                Spacer(Modifier.height(Spacing.md))
                Text(stringResource(R.string.link_warning_body), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.link_warning_stay)) } },
        dismissButton = {
            TextButton(onClick = {
                onDismiss()
                val uri = if (link.startsWith("http", ignoreCase = true)) link else "https://$link"
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri.toUri())) }
            }) { Text(stringResource(R.string.link_warning_open), color = MaterialTheme.colorScheme.error) }
        },
    )
}
