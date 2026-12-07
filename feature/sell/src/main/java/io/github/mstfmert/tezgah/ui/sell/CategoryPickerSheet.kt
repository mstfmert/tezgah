package io.github.mstfmert.tezgah.ui.sell

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.mstfmert.tezgah.core.ui.R
import io.github.mstfmert.tezgah.shared.CatalogDto
import io.github.mstfmert.tezgah.ui.components.iconVector
import io.github.mstfmert.tezgah.ui.components.label
import io.github.mstfmert.tezgah.ui.theme.Spacing

/** Two short lists instead of a deep tree: pick a group, then the exact category. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryPickerSheet(catalog: CatalogDto, selectedId: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    val postable = remember(catalog) { catalog.postableLeaves().map { it.id }.toSet() }
    val initialParent = selectedId?.let { catalog.category(it)?.parentId }
    var parentId by rememberSaveable { mutableStateOf(initialParent) }
    val parent = parentId?.let { catalog.category(it) }
    val rows = if (parent == null) {
        catalog.topLevel().filter { top -> top.isActive && (top.id in postable || catalog.children(top.id).any { it.id in postable }) }
    } else {
        catalog.children(parent.id).filter { it.id in postable }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                if (parent != null) {
                    IconButton(onClick = { parentId = null }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                } else {
                    Spacer(Modifier.width(Spacing.md))
                }
                Text(parent?.label() ?: stringResource(R.string.choose_category), style = MaterialTheme.typography.titleLarge)
            }
            LazyColumn(Modifier.fillMaxWidth()) {
                items(rows, key = { it.id }) { category ->
                    val isLeaf = catalog.isLeaf(category.id)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button) { if (isLeaf) onPick(category.id) else parentId = category.id }
                            .padding(horizontal = Spacing.screen, vertical = Spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (parent == null) {
                            Icon(category.iconVector, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(Spacing.lg))
                        }
                        Text(category.label(), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        when {
                            category.id == selectedId -> Icon(Icons.Outlined.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            !isLeaf -> Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                }
            }
        }
    }
}
