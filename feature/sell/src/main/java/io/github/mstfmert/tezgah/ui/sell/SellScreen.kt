package io.github.mstfmert.tezgah.ui.sell

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.domain.ListingDraft
import io.github.mstfmert.tezgah.shared.AttributeDto
import io.github.mstfmert.tezgah.shared.AttributeType
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.shared.CategoryDto
import io.github.mstfmert.tezgah.shared.FieldError
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.Money
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.components.AttributeForm
import io.github.mstfmert.tezgah.ui.components.PrimaryButton
import io.github.mstfmert.tezgah.ui.components.forField
import io.github.mstfmert.tezgah.ui.components.hint
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.text
import io.github.mstfmert.tezgah.ui.theme.Spacing
import io.github.mstfmert.tezgah.ui.theme.TezgahType
import java.io.File

@Composable
fun SellScreen(onPublish: (String) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, viewModel: SellViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val catalog by viewModel.catalog.collectAsStateWithLifecycle()
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val draft = state.draft

    val currentOnPublish by rememberUpdatedState(onPublish)
    LaunchedEffect(Unit) { viewModel.published.collect { currentOnPublish(it) } }
    BackHandler(enabled = draft.step > 0) { viewModel.back() }

    val errors = if (state.showErrors) {
        (draft.errors(draft.step, catalog) + state.serverErrors.filter { ListingDraft.stepOf(it.field) == draft.step }).distinctBy { it.field }
    } else {
        emptyList()
    }

    Column(modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        // Header: back or close, step title, progress.
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            if (draft.step > 0) {
                IconButton(onClick = { viewModel.back() }) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
                }
            } else {
                IconButton(onClick = { if (draft.isEmpty) onClose() else confirmDiscard = true }) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.close))
                }
            }
            Text(
                stringResource(R.string.step_of, draft.step + 1, ListingDraft.LAST_STEP + 1),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (!draft.isEmpty && draft.step > 0) {
                TextButton(onClick = { confirmDiscard = true }) { Text(stringResource(R.string.discard)) }
            }
        }
        LinearProgressIndicator(
            progress = { (draft.step + 1f) / (ListingDraft.LAST_STEP + 1) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screen).height(4.dp).clip(CircleShape),
            color = MaterialTheme.colorScheme.secondary,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            drawStopIndicator = {},
        )
        Spacer(Modifier.height(Spacing.xs))

        AnimatedContent(
            targetState = draft.step,
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally { if (forward) it / 4 else -it / 4 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 4 else it / 4 } + fadeOut())
            },
            label = "step",
            modifier = Modifier.weight(1f),
        ) { step ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.screen, vertical = Spacing.xl),
            ) {
                when (step) {
                    0 -> PhotosStep(
                        state = state,
                        errors = errors,
                        onAddPhotos = viewModel::addPhotos,
                        onRemovePhoto = viewModel::removePhoto,
                        onMakeCover = viewModel::makeCover,
                    )

                    1 -> DetailsStep(
                        state = state,
                        catalog = catalog,
                        errors = errors,
                        suggestions = remember(draft.title, catalog) { viewModel.suggestions(draft.title) },
                        onTitleChange = viewModel::setTitle,
                        onCategoryChange = viewModel::setCategory,
                        onConditionChange = viewModel::setCondition,
                        onAttributeChange = viewModel::setAttribute,
                        onDescriptionChange = viewModel::setDescription,
                    )

                    else -> PriceStep(
                        state = state,
                        catalog = catalog,
                        errors = errors,
                        onPriceChange = viewModel::setPrice,
                        onNegotiableChange = viewModel::setNegotiable,
                        onCityChange = viewModel::setCity,
                        onDistrictChange = viewModel::setDistrict,
                    )
                }
            }
        }

        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Spacing.screen, vertical = Spacing.md)) {
            state.error?.let {
                Text(
                    stringResource(it),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                Spacer(Modifier.height(Spacing.sm))
            }
            PrimaryButton(
                text = stringResource(if (draft.step == ListingDraft.LAST_STEP) R.string.publish else R.string.continue_),
                onClick = viewModel::next,
                loading = state.submitting,
                enabled = state.preparingPhotos == 0,
                accent = draft.step == ListingDraft.LAST_STEP,
                modifier = Modifier.testTag("sell_next"),
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    viewModel.discard()
                    onClose()
                }) { Text(stringResource(R.string.discard), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(stringResource(R.string.keep_editing)) } },
        )
    }
}

@Composable
private fun StepTitle(@StringRes title: Int, @StringRes subtitle: Int, modifier: Modifier = Modifier) {
    Column(modifier.padding(bottom = Spacing.xl)) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(Spacing.xs))
        Text(stringResource(subtitle), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------- Step 1: photos ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhotosStep(
    state: SellUiState,
    errors: List<FieldError>,
    onAddPhotos: (List<Uri>) -> Unit,
    onRemovePhoto: (String) -> Unit,
    onMakeCover: (String) -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier) {
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = Rules.MAX_PHOTOS),
        onAddPhotos,
    )
    val pick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val photos = state.draft.photos

    StepTitle(R.string.sell_photos_title, R.string.sell_photos_subtitle)

    if (photos.isEmpty() && state.preparingPhotos == 0) {
        Surface(
            onClick = pick,
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.5.dp, if (errors.forField("photos") != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().aspectRatio(1.2f).testTag("add_photos"),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(72.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(Spacing.lg))
                Text(stringResource(R.string.add_photos), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.photos_hint, Rules.MAX_PHOTOS),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    } else {
        // Rows of three built by hand: weighted, square tiles in a FlowRow measure as full-width.
        val tiles = photos.map { PhotoSlot.Photo(it) } +
            List(state.preparingPhotos) { PhotoSlot.Preparing } +
            if (state.remainingPhotos > 0) listOf(PhotoSlot.Add) else emptyList()
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            tiles.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    row.forEach { slot ->
                        val tile = Modifier.weight(1f).aspectRatio(1f)
                        when (slot) {
                            is PhotoSlot.Photo -> PhotoTile(
                                slot.path,
                                number = photos.indexOf(slot.path) + 1,
                                isCover = slot.path == photos.first(),
                                onRemove = { onRemovePhoto(slot.path) },
                                onMakeCover = { onMakeCover(slot.path) },
                                modifier = tile,
                            )

                            PhotoSlot.Preparing -> Box(
                                tile.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            }

                            PhotoSlot.Add -> Box(
                                tile.clip(MaterialTheme.shapes.small)
                                    .border(1.5.dp, MaterialTheme.colorScheme.outline, MaterialTheme.shapes.small)
                                    .clickable(role = Role.Button, onClick = pick),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(Icons.Outlined.AddAPhoto, contentDescription = stringResource(R.string.add_photos))
                            }
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.photos_count, photos.size, Rules.MAX_PHOTOS),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (errors.forField("photos") != null) {
        Spacer(Modifier.height(Spacing.sm))
        Text(
            stringResource(R.string.photos_required),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
    }

    Spacer(Modifier.height(Spacing.xl))
    Tip(Icons.Outlined.LightMode, R.string.photo_tip_light)
    Tip(Icons.Outlined.Star, R.string.photo_tip_cover)
    Tip(Icons.Outlined.AutoAwesome, R.string.photo_tip_privacy)
}

private sealed interface PhotoSlot {
    data class Photo(val path: String) : PhotoSlot
    data object Preparing : PhotoSlot
    data object Add : PhotoSlot
}

@Composable
private fun PhotoTile(
    path: String,
    number: Int,
    isCover: Boolean,
    onRemove: () -> Unit,
    onMakeCover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val coverLabel = stringResource(R.string.cover)
    Box(modifier) {
        AsyncImage(
            model = File(path),
            contentDescription = stringResource(R.string.a11y_photo, number).let { if (isCover) "$it, $coverLabel" else it },
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = stringResource(R.string.a11y_photo_options), role = Role.Button) { menu = true },
        )
        if (isCover) {
            Surface(
                color = Color.Black.copy(alpha = 0.6f),
                contentColor = Color.White,
                shape = RoundedCornerShape(50),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
            ) {
                Text(stringResource(R.string.cover), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
            }
        }
        // A 48 dp touch target around a small dark circle, kept inside the tile.
        Box(
            Modifier.align(Alignment.TopEnd).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRemove),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(24.dp).background(Color.Black.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.remove_photo), tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (!isCover) {
                DropdownMenuItem(text = { Text(stringResource(R.string.make_cover)) }, onClick = {
                    menu = false
                    onMakeCover()
                })
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.remove_photo)) }, onClick = {
                menu = false
                onRemove()
            })
        }
    }
}

@Composable
private fun Tip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: Int) {
    Row(Modifier.padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(Spacing.md))
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------- Step 2: what is it ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsStep(
    state: SellUiState,
    catalog: CatalogDto,
    errors: List<FieldError>,
    suggestions: List<CategoryDto>,
    onTitleChange: (String) -> Unit,
    onCategoryChange: (String) -> Unit,
    onConditionChange: (ItemCondition) -> Unit,
    onAttributeChange: (key: String, value: String?) -> Unit,
    onDescriptionChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier) {
    val draft = state.draft
    var picking by rememberSaveable { mutableStateOf(false) }
    val category = draft.categoryId?.let { catalog.category(it) }

    StepTitle(R.string.sell_details_title, R.string.sell_details_subtitle)

    OutlinedTextField(
        value = draft.title,
        onValueChange = onTitleChange,
        label = { Text(stringResource(R.string.title)) },
        placeholder = { Text(stringResource(R.string.title_placeholder)) },
        singleLine = true,
        isError = errors.forField("title") != null,
        supportingText = { Text(errors.forField("title")?.text() ?: "${draft.title.length}/${Rules.TITLE_MAX}") },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().testTag("title"),
    )

    Spacer(Modifier.height(Spacing.md))
    Text(stringResource(R.string.category), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(Spacing.sm))
    val otherSuggestions = suggestions.filter { it.id != draft.categoryId }
    if (otherSuggestions.isNotEmpty()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
            Spacer(Modifier.width(Spacing.xs))
            Text(stringResource(R.string.suggested), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            otherSuggestions.forEach { suggestion ->
                val parent = suggestion.parentId?.let { catalog.category(it) }
                FilterChip(
                    selected = false,
                    onClick = { onCategoryChange(suggestion.id) },
                    label = { Text(listOfNotNull(parent?.label(), suggestion.label()).joinToString(" › ")) },
                    shape = CircleShape,
                    modifier = Modifier.testTag("suggestion_${suggestion.id}"),
                )
            }
        }
        Spacer(Modifier.height(Spacing.sm))
    }
    Surface(
        onClick = { picking = true },
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (errors.forField("categoryId") != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Text(
                category?.let { c -> listOfNotNull(c.parentId?.let { catalog.category(it) }?.label(), c.label()).joinToString(" › ") }
                    ?: stringResource(R.string.choose_category),
                style = MaterialTheme.typography.bodyLarge,
                color = if (category == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null)
        }
    }
    errors.forField("categoryId")?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = Spacing.lg, top = 4.dp)) }

    Spacer(Modifier.height(Spacing.xl))
    Text(stringResource(R.string.condition), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(Spacing.sm))
    ItemCondition.entries.forEach { condition ->
        val selected = draft.condition == condition
        Surface(
            shape = MaterialTheme.shapes.small,
            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = Spacing.sm)
                .clip(MaterialTheme.shapes.small)
                .selectable(selected = selected, role = Role.RadioButton) { onConditionChange(condition) },
        ) {
            Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
                Text(stringResource(condition.label), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(condition.hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    errors.forField("condition")?.let { Text(stringResource(R.string.condition_required), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

    draft.categoryId?.let { id -> AttributeForm(catalog, id, draft.attributes, errors, onAttributeChange) }

    Spacer(Modifier.height(Spacing.lg))
    OutlinedTextField(
        value = draft.description,
        onValueChange = onDescriptionChange,
        label = { Text(stringResource(R.string.description)) },
        placeholder = { Text(stringResource(R.string.description_placeholder)) },
        minLines = 4,
        maxLines = 10,
        isError = errors.forField("description") != null,
        supportingText = { Text(errors.forField("description")?.text() ?: "${draft.description.length}/${Rules.DESCRIPTION_MAX}") },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().testTag("description"),
    )

    if (picking) {
        CategoryPickerSheet(
            catalog = catalog,
            selectedId = draft.categoryId,
            onPick = {
                onCategoryChange(it)
                picking = false
            },
            onDismiss = { picking = false },
        )
    }
}

// ---------- Step 3: price and place ----------

@Composable
private fun PriceStep(
    state: SellUiState,
    catalog: CatalogDto,
    errors: List<FieldError>,
    onPriceChange: (String) -> Unit,
    onNegotiableChange: (Boolean) -> Unit,
    onCityChange: (String) -> Unit,
    onDistrictChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) = Column(modifier) {
    val draft = state.draft
    StepTitle(R.string.sell_price_title, R.string.sell_price_subtitle)

    OutlinedTextField(
        value = draft.price,
        onValueChange = onPriceChange,
        label = { Text(stringResource(R.string.price)) },
        suffix = { Text("₺", style = TezgahType.extra.priceLarge) },
        textStyle = TezgahType.extra.priceLarge,
        singleLine = true,
        isError = errors.forField("price") != null,
        supportingText = errors.forField("price")?.let { { Text(it.text()) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().testTag("price"),
    )

    state.priceHint?.takeIf { it.sampleSize >= 3 && it.lowKurus != null && it.highKurus != null }?.let { hint ->
        Spacer(Modifier.height(Spacing.sm))
        Surface(color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, shape = MaterialTheme.shapes.small) {
            Row(Modifier.fillMaxWidth().padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Insights, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Spacing.md))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.price_hint, Money.format(hint.lowKurus!!), Money.format(hint.highKurus!!)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(pluralStringResource(R.plurals.price_hint_source, hint.sampleSize, hint.sampleSize), style = MaterialTheme.typography.bodySmall)
                }
                hint.medianKurus?.let { median ->
                    TextButton(onClick = { onPriceChange((median / KURUS_PER_LIRA).toString()) }) { Text(stringResource(R.string.use_price)) }
                }
            }
        }
    }

    Spacer(Modifier.height(Spacing.md))
    Row(
        Modifier.fillMaxWidth().toggleable(value = draft.negotiable, role = Role.Switch, onValueChange = onNegotiableChange).padding(vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.negotiable), style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.negotiable_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = draft.negotiable, onCheckedChange = null)
    }

    Spacer(Modifier.height(Spacing.lg))
    Text(stringResource(R.string.location), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(Spacing.sm))
    Row {
        OutlinedTextField(
            value = draft.city,
            onValueChange = onCityChange,
            label = { Text(stringResource(R.string.city)) },
            singleLine = true,
            isError = errors.forField("city") != null,
            supportingText = errors.forField("city")?.let { { Text(it.text()) } },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.weight(1f).testTag("city"),
        )
        Spacer(Modifier.width(Spacing.sm))
        OutlinedTextField(
            value = draft.district,
            onValueChange = onDistrictChange,
            label = { Text(stringResource(R.string.district_optional)) },
            singleLine = true,
            isError = errors.forField("district") != null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.weight(1f),
        )
    }
    Text(
        stringResource(R.string.location_privacy),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // A small preview of how the listing will look in the feed.
    Spacer(Modifier.height(Spacing.xl))
    Text(stringResource(R.string.preview), style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(Spacing.sm))
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(Spacing.md), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = draft.photos.firstOrNull()?.let(::File),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(72.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(draft.priceKurus?.let { Money.format(it) } ?: "—", style = TezgahType.extra.price)
                Text(draft.title.ifBlank { "—" }, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Text(
                    listOfNotNull(draft.categoryId?.let { catalog.category(it) }?.label(), draft.condition?.let { stringResource(it.label) }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    Spacer(Modifier.height(Spacing.md))
    Text(stringResource(R.string.publish_rules), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private const val KURUS_PER_LIRA = 100
