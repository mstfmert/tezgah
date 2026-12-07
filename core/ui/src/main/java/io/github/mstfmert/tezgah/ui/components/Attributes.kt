package io.github.mstfmert.tezgah.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.SuggestionChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.AttributeDto
import io.github.mstfmert.tezgah.shared.AttributeFilter
import io.github.mstfmert.tezgah.shared.AttributeGroup
import io.github.mstfmert.tezgah.shared.AttributeType
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.TurkishText
import io.github.mstfmert.tezgah.ui.theme.Spacing

/** Selects with more options than this open a searchable list instead of showing every chip. */
private const val CHIP_LIMIT = 8

private val AttributeGroup.title: Int
    get() = when (this) {
        AttributeGroup.GENERAL -> R.string.attr_group_general
        AttributeGroup.SPECS -> R.string.attr_group_specs
        AttributeGroup.CONDITION -> R.string.attr_group_condition
    }

/**
 * Every field a category asks for, in three sections (what it is, specs, condition). Required fields
 * come first in each section and yes/no questions last, so the form reads top to bottom.
 */
@Composable
fun AttributeForm(
    catalog: CatalogDto,
    categoryId: String,
    values: Map<String, String>,
    errors: List<FieldError>,
    onChange: (key: String, value: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val category = catalog.category(categoryId) ?: return
    val fields = category.attributes.mapNotNull { ref -> catalog.attribute(ref.key)?.let { it to ref.required } }
    if (fields.isEmpty()) return
    Column(modifier) {
        AttributeGroup.entries.forEach { group ->
            val inGroup = fields.filter { it.first.group == group }
                .sortedWith(compareBy({ !it.second }, { it.first.type == AttributeType.BOOLEAN }))
            if (inGroup.isEmpty()) return@forEach
            Spacer(Modifier.height(Spacing.lg))
            Text(stringResource(group.title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Spacing.sm))
            inGroup.forEach { (attribute, required) ->
                AttributeInput(
                    attribute = attribute,
                    required = required,
                    value = values[attribute.key],
                    values = values,
                    error = errors.forField("attributes.${attribute.key}")?.text(),
                    onChange = { onChange(attribute.key, it) },
                )
                Spacer(Modifier.height(Spacing.md))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttributeInput(
    attribute: AttributeDto,
    required: Boolean,
    value: String?,
    values: Map<String, String>,
    error: String?,
    onChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = attribute.label() + if (required) " *" else ""
    val tag = modifier.testTag("attr_${attribute.key}")
    when (attribute.type) {
        AttributeType.SELECT -> if (attribute.options.size <= CHIP_LIMIT) {
            Column(tag) {
                FieldLabel(title, error != null)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    attribute.options.forEach { option ->
                        val on = value == option.value
                        SelectChip(option.label(), on, onClick = { onChange(if (on) null else option.value) })
                    }
                }
                if (error != null) ErrorText(error)
            }
        } else {
            OptionPicker(attribute, title, value, error, onChange, tag)
        }

        AttributeType.BOOLEAN -> Row(
            tag.fillMaxWidth().heightIn(min = 48.dp).toggleable(value = value == "true", role = Role.Switch) { onChange(it.toString()) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Switch(checked = value == "true", onCheckedChange = null)
        }

        AttributeType.NUMBER -> OutlinedTextField(
            value = value.orEmpty(),
            onValueChange = { v -> onChange(v.filter(Char::isDigit).take(12).ifEmpty { null }) },
            label = { Text(title) },
            suffix = attribute.unit?.let { { Text(it) } },
            singleLine = true,
            isError = error != null,
            supportingText = error?.let { { Text(it) } },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            shape = MaterialTheme.shapes.small,
            modifier = tag.fillMaxWidth(),
        )

        AttributeType.TEXT -> Column(tag) {
            OutlinedTextField(
                value = value.orEmpty(),
                onValueChange = { v -> onChange(v.take(attribute.maxLength).ifEmpty { null }) },
                label = { Text(title) },
                singleLine = true,
                isError = error != null,
                supportingText = error?.let { { Text(it) } },
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            )
            val suggestions = remember(attribute, values, value) { matchingSuggestions(attribute.suggestionsFor(values), value.orEmpty()) }
            if (suggestions.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    contentPadding = PaddingValues(top = Spacing.xs),
                ) {
                    items(suggestions, key = { it }) { suggestion ->
                        SuggestionChip(
                            onClick = { onChange(suggestion) },
                            label = { Text(suggestion) },
                            shape = CircleShape,
                            colors = SuggestionChipDefaults.suggestionChipColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        )
                    }
                }
            }
        }
    }
}

/** Suggestions that contain what was typed (ignoring Turkish letters and case), leaving out an exact match. */
internal fun matchingSuggestions(all: List<String>, typed: String, limit: Int = 12): List<String> {
    val query = TurkishText.fold(typed.trim())
    if (query.isEmpty()) return all.take(limit)
    return all.asSequence()
        .filter { TurkishText.fold(it) != query && query in TurkishText.fold(it) }
        .sortedBy { !TurkishText.fold(it).startsWith(query) }
        .take(limit)
        .toList()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionPicker(
    attribute: AttributeDto,
    title: String,
    value: String?,
    error: String?,
    onChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(modifier) {
        Surface(
            shape = MaterialTheme.shapes.small,
            border = BorderStroke(1.dp, if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().clickable(role = Role.DropdownList) { open = true },
        ) {
            Row(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        value?.let { attribute.option(it)?.label() } ?: stringResource(R.string.choose),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                }
                Icon(Icons.Outlined.ExpandMore, contentDescription = null)
            }
        }
        if (error != null) ErrorText(error)
    }
    if (open) {
        var query by remember { mutableStateOf("") }
        val turkish = isTurkish()
        ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.navigationBarsPadding()) {
                Text(attribute.label(), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = Spacing.screen))
                if (attribute.options.size > 12) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.search_options)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        shape = CircleShape,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen, vertical = Spacing.sm),
                    )
                }
                val folded = TurkishText.fold(query)
                val options = attribute.options.filter { folded.isEmpty() || folded in TurkishText.fold(if (turkish) it.tr else it.en) }
                LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    items(options, key = { it.value }) { option ->
                        val on = option.value == value
                        ListItem(
                            headlineContent = { Text(option.label(), fontWeight = if (on) FontWeight.SemiBold else null) },
                            trailingContent = if (on) ({ Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }) else null,
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.selectable(selected = on, role = Role.RadioButton) {
                                onChange(if (on) null else option.value)
                                open = false
                            },
                        )
                    }
                }
                Spacer(Modifier.height(Spacing.md))
            }
        }
    }
}

// ---------- Listing page ----------

/**
 * A listing's details as a spec sheet: one card per section with values in two columns, and the
 * yes-answers ("Under warranty", "IMEI registered") as ticked features. "Repaired" stands out on its own.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpecSheet(catalog: CatalogDto, categoryId: String, values: Map<String, String>, modifier: Modifier = Modifier) {
    val category = catalog.category(categoryId)
    val order = category?.attributes?.map { it.key }.orEmpty()
    val known = values.mapNotNull { (key, value) -> catalog.attribute(key)?.let { it to value } }
        .sortedBy { (attribute, _) -> order.indexOf(attribute.key).let { if (it < 0) Int.MAX_VALUE else it } }
    if (known.isEmpty()) return
    val features = known.filter { (a, v) -> a.type == AttributeType.BOOLEAN && v == "true" }.map { it.first }

    Column(modifier) {
        AttributeGroup.entries.forEach { group ->
            val rows = known.filter { (a, _) -> a.group == group && a.type != AttributeType.BOOLEAN }
            if (rows.isEmpty()) return@forEach
            Text(stringResource(group.title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Spacing.sm))
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(vertical = Spacing.xs)) {
                    rows.chunked(2).forEachIndexed { index, pair ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = Spacing.lg), color = MaterialTheme.colorScheme.outlineVariant)
                        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                            pair.forEach { (attribute, value) ->
                                Column(Modifier.weight(1f).padding(end = Spacing.sm)) {
                                    Text(attribute.label(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(attribute.display(value), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            Spacer(Modifier.height(Spacing.lg))
        }
        if (features.isNotEmpty()) {
            Text(stringResource(R.string.attr_features), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Spacing.sm))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                features.forEach { attribute ->
                    val repaired = attribute.key == "repaired"
                    FeatureTag(
                        attribute.label(),
                        if (repaired) Icons.Outlined.Build else Icons.Outlined.Check,
                        warning = repaired,
                    )
                }
            }
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun FeatureTag(text: String, icon: ImageVector, warning: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (warning) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
        contentColor = if (warning) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(Modifier.padding(horizontal = Spacing.md, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

// ---------- Search filters ----------

/**
 * One attribute filter: several choices for a select (any of them matches), a min–max range for a
 * number, and the popular values for a text field such as a brand. Yes/no attributes are shown
 * together by [FeatureFilters].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttributeFilterInput(
    attribute: AttributeDto,
    raw: String?,
    parentRaw: String?,
    onChange: (String?) -> Unit,
    modifier: Modifier = Modifier,
    parentLabel: String? = null,
) {
    val current = raw?.let { AttributeFilter.parse(attribute, it) }
    Column(modifier.testTag("filter_${attribute.key}")) {
        Text(attribute.label(), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = Spacing.xs))
        when (attribute.type) {
            AttributeType.NUMBER -> {
                val range = current as? AttributeFilter.Range
                Row {
                    listOf(true, false).forEach { isMin ->
                        if (!isMin) Spacer(Modifier.width(Spacing.sm))
                        OutlinedTextField(
                            value = (if (isMin) range?.min else range?.max)?.toString().orEmpty(),
                            onValueChange = { v ->
                                val number = v.filter(Char::isDigit).take(12).toLongOrNull()
                                val next = if (isMin) AttributeFilter.range(number, range?.max) else AttributeFilter.range(range?.min, number)
                                onChange(next.ifEmpty { null })
                            },
                            label = { Text(stringResource(if (isMin) R.string.range_min else R.string.range_max)) },
                            suffix = attribute.unit?.let { { Text(it) } },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            else -> {
                val chosen = (current as? AttributeFilter.AnyOf)?.values.orEmpty()
                // Model suggestions follow the brand when exactly one brand is chosen.
                val parentValue = parentRaw?.split(AttributeFilter.SEPARATOR)?.singleOrNull()
                val choices: List<Pair<String, String>> = if (attribute.type == AttributeType.SELECT) {
                    attribute.options.map { it.value to it.label() }
                } else {
                    val parentKey = attribute.suggestionsFrom
                    val context = if (parentKey != null && parentValue != null) mapOf(parentKey to parentValue) else emptyMap()
                    (attribute.suggestionsFor(context).take(16) + chosen).distinct().map { it to it }
                }
                if (choices.isEmpty()) {
                    // Models are only suggested for one chosen brand; say so instead of an empty section.
                    if (parentLabel != null) {
                        Text(
                            stringResource(R.string.filter_choose_parent_first, parentLabel),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    return@Column
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    choices.forEach { (value, text) ->
                        val on = value in chosen
                        SelectChip(text, on, onClick = {
                            val next = if (on) chosen - value else chosen + value
                            onChange(AttributeFilter.anyOf(next).ifEmpty { null })
                        })
                    }
                }
            }
        }
    }
}

/** Yes/no filters ("Under warranty", "Unopened") as one row of toggles. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FeatureFilters(
    attributes: List<AttributeDto>,
    values: Map<String, String>,
    onChange: (key: String, value: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (attributes.isEmpty()) return
    Column(modifier) {
        Text(stringResource(R.string.attr_features), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = Spacing.xs))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            attributes.forEach { attribute ->
                val on = values[attribute.key] == "true"
                SelectChip(attribute.label(), on, onClick = { onChange(attribute.key, if (on) null else "true") })
            }
        }
    }
}

@Composable
fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilterChip(
        modifier = modifier,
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

@Composable
private fun FieldLabel(text: String, error: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Spacing.xs),
    )
}

@Composable
private fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
}
