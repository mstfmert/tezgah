package io.github.mstfmert.tezgah.ui.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.MessageDto
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.OfferStatus
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.SecondaryButton
import io.github.mstfmert.tezgah.ui.theme.Spacing
import kotlin.math.roundToInt

/** Quick discounts offered as one-tap chips, in percent off the asking price. */
private val QuickDiscounts = listOf(5, 10, 15)

/**
 * The row above the message field: quick questions for a buyer who hasn't written yet, and the
 * "Make an offer" chip whenever the seller takes offers.
 */
@Composable
internal fun ChatActions(
    canOffer: Boolean,
    quickReplies: Boolean,
    onOffer: () -> Unit,
    onQuickReply: (String) -> Unit,
) {
    if (!canOffer && !quickReplies) return
    val questions = listOf(R.string.quick_still_available, R.string.quick_last_price, R.string.quick_where_meet)
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = Spacing.md),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        if (canOffer) {
            AssistChip(
                onClick = onOffer,
                label = { Text(stringResource(R.string.make_offer)) },
                leadingIcon = { Icon(Icons.Outlined.LocalOffer, contentDescription = null, modifier = Modifier.size(18.dp)) },
                colors = AssistChipDefaults.assistChipColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    leadingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                border = null,
                modifier = Modifier.testTag("make_offer"),
            )
        }
        if (quickReplies) {
            for (question in questions) {
                val text = stringResource(question)
                AssistChip(onClick = { onQuickReply(text) }, label = { Text(text) })
            }
        }
    }
}

/** An offer in the conversation: the amount, how far below the price it is, and where it stands. */
@Composable
internal fun OfferBubble(
    offer: MessageDto,
    mine: Boolean,
    status: OfferStatus,
    listingPriceKurus: Long,
    canAnswer: Boolean,
    busy: Boolean,
    footer: String,
    onAnswer: (accept: Boolean) -> Unit,
) {
    val amount = offer.amountKurus ?: return
    val shape = RoundedCornerShape(20.dp)
    Column(horizontalAlignment = if (mine) Alignment.End else Alignment.Start, modifier = Modifier.fillMaxWidth()) {
        Surface(
            shape = shape,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, if (status == OfferStatus.PENDING) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(min = 220.dp, max = 300.dp).testTag("offer"),
        ) {
            Column(Modifier.padding(Spacing.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocalOffer, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(if (mine) R.string.your_offer else R.string.offer_received),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    OfferStatusTag(status)
                }
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    Money.format(amount),
                    style = MaterialTheme.typography.headlineSmall,
                    textDecoration = if (status == OfferStatus.SUPERSEDED || status == OfferStatus.DECLINED) TextDecoration.LineThrough else null,
                )
                if (listingPriceKurus > amount) {
                    val percent = ((listingPriceKurus - amount) * 100.0 / listingPriceKurus).roundToInt()
                    Text(
                        stringResource(R.string.offer_below_price, percent, Money.format(listingPriceKurus)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (canAnswer && status == OfferStatus.PENDING) {
                    Spacer(Modifier.height(Spacing.md))
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        SecondaryButton(
                            text = stringResource(R.string.decline),
                            onClick = { onAnswer(false) },
                            enabled = !busy,
                            icon = Icons.Outlined.Close,
                            modifier = Modifier.weight(1f).testTag("decline_offer"),
                        )
                        PrimaryButton(
                            text = stringResource(R.string.accept),
                            onClick = { onAnswer(true) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f).testTag("accept_offer"),
                        )
                    }
                }
            }
        }
        Text(
            footer,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 2.dp),
        )
    }
}

@Composable
private fun OfferStatusTag(status: OfferStatus) {
    val (text, container, content) = when (status) {
        OfferStatus.PENDING -> Triple(R.string.offer_pending, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        OfferStatus.ACCEPTED -> Triple(R.string.offer_accepted, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        OfferStatus.DECLINED -> Triple(R.string.offer_declined, MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
        OfferStatus.SUPERSEDED -> Triple(R.string.offer_superseded, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Surface(color = container, contentColor = content, shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (status == OfferStatus.ACCEPTED) {
                Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(2.dp))
            }
            Text(stringResource(text), style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** The buyer picks an amount: typed, or one tap on a quick discount. Lowballs are stopped here already. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun OfferSheet(
    listingPriceKurus: Long,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (Long) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf(liraInput(discounted(listingPriceKurus, 10))) }
    val amount = Money.parseLira(input)
    val error = amount?.let { Rules.validateOffer(it, listingPriceKurus).firstOrNull()?.rule }
    val minimum = remember(listingPriceKurus) { Money.format(Rules.minOffer(listingPriceKurus)) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.screen).padding(bottom = Spacing.lg)) {
            Text(stringResource(R.string.make_offer), style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(Spacing.xs))
            Text(
                stringResource(R.string.offer_asking_price, Money.format(listingPriceKurus)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Spacing.lg))
            OutlinedTextField(
                value = input,
                onValueChange = { value -> input = value.filter { it.isDigit() || it == '.' || it == ',' }.take(12) },
                label = { Text(stringResource(R.string.your_offer)) },
                prefix = { Text("₺") },
                singleLine = true,
                isError = error != null,
                supportingText = {
                    Text(
                        when (error) {
                            FieldError.Rule.OUT_OF_RANGE -> stringResource(R.string.offer_error_above)
                            FieldError.Rule.TOO_SHORT -> stringResource(R.string.offer_error_low, minimum)
                            else -> stringResource(R.string.offer_hint)
                        },
                    )
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                textStyle = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.fillMaxWidth().testTag("offer_amount"),
            )
            Spacer(Modifier.height(Spacing.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                for (percent in QuickDiscounts) {
                    val value = discounted(listingPriceKurus, percent)
                    FilterChip(
                        selected = amount == value,
                        onClick = { input = liraInput(value) },
                        label = { Text(stringResource(R.string.discount_chip, percent)) },
                    )
                }
            }
            Spacer(Modifier.height(Spacing.lg))
            PrimaryButton(
                text = stringResource(R.string.send_offer),
                onClick = { amount?.let(onSubmit) },
                enabled = !busy && amount != null && error == null,
                modifier = Modifier.fillMaxWidth().testTag("send_offer"),
            )
        }
    }
}

/** The price less [percent], rounded down to whole lira so offers read naturally. */
private fun discounted(priceKurus: Long, percent: Int): Long = (priceKurus * (100 - percent) / 100) / 100 * 100

/** What the amount field shows for an amount: whole lira with Turkish thousands separators. */
private fun liraInput(kurus: Long): String = Money.format(kurus).filter { it.isDigit() || it == '.' || it == ',' }
