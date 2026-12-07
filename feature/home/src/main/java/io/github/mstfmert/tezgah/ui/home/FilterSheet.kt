package io.github.mstfmert.tezgah.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.AttributeType
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.ui.components.AttributeFilterInput
import io.github.mstfmert.tezgah.ui.components.FeatureFilters
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(catalog: CatalogDto, initial: ListingQuery, onDismiss: () -> Unit, onApply: (ListingQuery) -> Unit) {
    var categoryId by remember { mutableStateOf(initial.categoryId) }
    var attributes by remember { mutableStateOf(initial.attributes) }
    var city by remember { mutableStateOf(initial.city) }
    var district by remember { mutableStateOf(initial.district) }
    var minPrice by remember { mutableStateOf(initial.minPriceKurus?.let { (it / 100).toString() }.orEmpty()) }
    var maxPrice by remember { mutableStateOf(initial.maxPriceKurus?.let { (it / 100).toString() }.orEmpty()) }
    var sort by remember { mutableStateOf(initial.sort) }

    val topLevel = remember(catalog) { catalog.topLevel().filter { it.isActive } }
    val selected = categoryId?.let { catalog.category(it) }
    val top = selected?.let { s -> topLevel.firstOrNull { s.id in catalog.subtreeIds(it.id) } }
    val subcategories = top?.let { catalog.children(it.id) }.orEmpty()
    // Attribute filters only make sense once the category is specific enough to have them.
    val filterable = selected?.takeIf { catalog.isLeaf(it.id) }?.let { catalog.filterableAttributes(it.id) }.orEmpty()
    val valueFilters = filterable.filter { it.type != AttributeType.BOOLEAN }
    val featureFilters = filterable.filter { it.type == AttributeType.BOOLEAN }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.screen)
                .imePadding()
                .navigationBarsPadding(),
        ) {
            Text(stringResource(R.string.filters), style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(Spacing.lg))

            Label(R.string.category)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                topLevel.forEach { category ->
                    Chip(category.label(), selected = top?.id == category.id) {
                        categoryId = if (top?.id == category.id) null else category.id
                        attributes = emptyMap()
                    }
                }
            }
            if (subcategories.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.md))
                Label(R.string.subcategory)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    subcategories.forEach { sub ->
                        Chip(sub.label(), selected = categoryId == sub.id) {
                            categoryId = if (categoryId == sub.id) top?.id else sub.id
                            attributes = emptyMap()
                        }
                    }
                }
            }

            valueFilters.forEach { attribute ->
                Spacer(Modifier.height(Spacing.md))
                AttributeFilterInput(
                    attribute = attribute,
                    raw = attributes[attribute.key],
                    parentRaw = attribute.suggestionsFrom?.let { attributes[it] },
                    parentLabel = attribute.suggestionsFrom?.let { key -> filterable.firstOrNull { it.key == key }?.label() },
                    onChange = { value -> attributes = if (value == null) attributes - attribute.key else attributes + (attribute.key to value) },
                )
            }
            if (featureFilters.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.md))
                FeatureFilters(featureFilters, attributes, onChange = { key, value ->
                    attributes = if (value == null) attributes - key else attributes + (key to value)
                })
            }

            Spacer(Modifier.height(Spacing.lg))
            Label(R.string.location)
            Row {
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it.take(40) },
                    label = { Text(stringResource(R.string.city)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Spacing.sm))
                OutlinedTextField(
                    value = district,
                    onValueChange = { district = it.take(40) },
                    label = { Text(stringResource(R.string.district)) },
                    singleLine = true,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(Spacing.lg))
            Label(R.string.price_range)
            Row {
                OutlinedTextField(
                    value = minPrice,
                    onValueChange = { minPrice = it.filter(Char::isDigit).take(9) },
                    label = { Text(stringResource(R.string.min_price)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(Spacing.sm))
                OutlinedTextField(
                    value = maxPrice,
                    onValueChange = { maxPrice = it.filter(Char::isDigit).take(9) },
                    label = { Text(stringResource(R.string.max_price)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(Modifier.height(Spacing.lg))
            Label(R.string.sort_by)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                SortOrder.entries.forEach { order ->
                    Chip(stringResource(order.label), selected = sort == order) { sort = order }
                }
            }

            Spacer(Modifier.height(Spacing.xl))
            Row {
                OutlinedButton(
                    onClick = {
                        categoryId = null
                        attributes = emptyMap()
                        city = ""
                        district = ""
                        minPrice = ""
                        maxPrice = ""
                        sort = SortOrder.NEWEST
                    },
                    shape = CircleShape,
                    modifier = Modifier.height(56.dp),
                ) { Text(stringResource(R.string.reset)) }
                Spacer(Modifier.width(Spacing.md))
                PrimaryButton(
                    text = stringResource(R.string.show_results),
                    onClick = {
                        onApply(
                            initial.copy(
                                categoryId = categoryId,
                                attributes = attributes,
                                city = city.trim(),
                                district = district.trim(),
                                minPriceKurus = Money.parseLira(minPrice),
                                maxPriceKurus = Money.parseLira(maxPrice),
                                sort = sort,
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun Label(res: Int) {
    Text(stringResource(res), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = Spacing.sm))
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}
