package io.github.mstfmert.tezgah.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.mstfmert.tezgah.R
import io.github.mstfmert.tezgah.core.Money
import io.github.mstfmert.tezgah.shared.ListingQuery
import io.github.mstfmert.tezgah.shared.SortOrder
import io.github.mstfmert.tezgah.ui.components.label

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilterSheet(initial: ListingQuery, onApply: (ListingQuery) -> Unit, onDismiss: () -> Unit) {
    var city by rememberSaveable { mutableStateOf(initial.city) }
    var min by rememberSaveable { mutableStateOf(initial.minPriceKurus?.let { (it / 100).toString() }.orEmpty()) }
    var max by rememberSaveable { mutableStateOf(initial.maxPriceKurus?.let { (it / 100).toString() }.orEmpty()) }
    var sort by rememberSaveable { mutableStateOf(initial.sort) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.filters), style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(city, { city = it }, label = { Text(stringResource(R.string.city)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    min, { min = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.min_price)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    max, { max = it.filter(Char::isDigit) }, label = { Text(stringResource(R.string.max_price)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f),
                )
            }
            Text(stringResource(R.string.sort_by), style = MaterialTheme.typography.titleSmall)
            SortOrder.entries.forEach { option ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = sort == option, onClick = { sort = option }, role = Role.RadioButton).padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = sort == option, onClick = null)
                    Text(stringResource(option.label), Modifier.padding(start = 12.dp))
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { onApply(ListingQuery()) }, modifier = Modifier.weight(1f)) { Text(stringResource(R.string.reset)) }
                Button(
                    onClick = {
                        onApply(
                            initial.copy(
                                city = city.trim(),
                                minPriceKurus = Money.parseLira(min),
                                maxPriceKurus = Money.parseLira(max),
                                sort = sort,
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.apply)) }
            }
        }
    }
}
