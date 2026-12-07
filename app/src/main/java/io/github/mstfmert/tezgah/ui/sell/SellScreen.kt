package io.github.mstfmert.tezgah.ui.sell

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.shared.Category
import io.github.mstfmert.tezgah.shared.ItemCondition
import io.github.mstfmert.tezgah.shared.Rules
import io.github.mstfmert.tezgah.ui.components.SectionTitle
import io.github.mstfmert.tezgah.ui.components.forField
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.components.text

@Composable
fun SellScreen(onPublished: (Long) -> Unit, viewModel: SellViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.published.collect(onPublished) }

    // The system photo picker needs no storage permission.
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(Rules.MAX_PHOTOS),
    ) { uris -> viewModel.addPhotos(uris) }

    SellContent(
        state = state,
        onAddPhotos = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onRemovePhoto = viewModel::removePhoto,
        onTitle = viewModel::setTitle,
        onDescription = viewModel::setDescription,
        onPrice = viewModel::setPrice,
        onCategory = viewModel::setCategory,
        onCondition = viewModel::setCondition,
        onCity = viewModel::setCity,
        onPublish = viewModel::publish,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SellContent(
    state: SellUiState,
    onAddPhotos: () -> Unit,
    onRemovePhoto: (Uri) -> Unit,
    onTitle: (String) -> Unit,
    onDescription: (String) -> Unit,
    onPrice: (String) -> Unit,
    onCategory: (Category) -> Unit,
    onCondition: (ItemCondition) -> Unit,
    onCity: (String) -> Unit,
    onPublish: () -> Unit,
) {
    val errors = state.fieldErrors
    Scaffold(topBar = { TopAppBar(title = { Text(stringResource(R.string.sell_title)) }) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                if (state.remainingPhotos > 0) {
                    item {
                        OutlinedCard(
                            onClick = onAddPhotos,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                            modifier = Modifier.size(104.dp).testTag("addPhotos"),
                        ) {
                            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Outlined.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(stringResource(R.string.add_photos), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                items(state.photos, key = { it.toString() }) { uri ->
                    Box(Modifier.size(104.dp).clip(MaterialTheme.shapes.medium)) {
                        AsyncImage(model = uri, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        IconButton(
                            onClick = { onRemovePhoto(uri) },
                            modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).background(Color.Black.copy(alpha = 0.5f), CircleShape),
                        ) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_photo), tint = Color.White, modifier = Modifier.size(16.dp)) }
                    }
                }
            }
            Text(stringResource(R.string.photos_hint, Rules.MAX_PHOTOS), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            OutlinedTextField(
                state.title, onTitle, label = { Text(stringResource(R.string.title)) }, singleLine = true,
                isError = errors.forField("title") != null,
                supportingText = { errors.forField("title")?.let { Text(it.text()) } ?: Text("${state.title.trim().length}/${Rules.TITLE_MAX}") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().testTag("title"),
            )
            OutlinedTextField(
                state.price, onPrice, label = { Text(stringResource(R.string.price)) }, singleLine = true,
                isError = errors.forField("price") != null,
                supportingText = errors.forField("price")?.let { { Text(it.text()) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().testTag("price"),
            )
            OutlinedTextField(
                state.description, onDescription, label = { Text(stringResource(R.string.description)) }, minLines = 4,
                isError = errors.forField("description") != null,
                supportingText = errors.forField("description")?.let { { Text(it.text()) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth().testTag("description"),
            )
            OutlinedTextField(
                state.city, onCity, label = { Text(stringResource(R.string.city)) }, singleLine = true,
                isError = errors.forField("city") != null,
                supportingText = errors.forField("city")?.let { { Text(it.text()) } },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth().testTag("city"),
            )

            SectionTitle(stringResource(R.string.category))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Category.entries) { c ->
                    FilterChip(selected = state.category == c, onClick = { onCategory(c) }, label = { Text(stringResource(c.label)) })
                }
            }
            SectionTitle(stringResource(R.string.condition))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ItemCondition.entries) { c ->
                    FilterChip(selected = state.condition == c, onClick = { onCondition(c) }, label = { Text(stringResource(c.label)) })
                }
            }

            state.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = onPublish,
                enabled = !state.submitting,
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp).height(52.dp).testTag("publish"),
            ) {
                if (state.submitting) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text(stringResource(R.string.publish))
            }
        }
    }
}
