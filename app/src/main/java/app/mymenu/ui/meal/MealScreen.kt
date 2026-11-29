package app.mymenu.ui.meal

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mymenu.R
import app.mymenu.domain.Confidence
import app.mymenu.domain.Meal
import app.mymenu.ui.common.NutrientsCard
import app.mymenu.ui.common.dayLabel
import app.mymenu.ui.common.fmt
import app.mymenu.ui.common.label
import coil3.compose.AsyncImage
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MealScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onSaved: () -> Unit,
    vm: MealViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val saved by vm.saved.collectAsStateWithLifecycle()
    val hint by vm.hint.collectAsStateWithLifecycle()
    LaunchedEffect(saved) { if (saved) onSaved() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.meal_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AsyncImage(
                model = File(vm.photoPath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)),
            )

            when (val s = state) {
                MealUiState.Analyzing -> Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Text(stringResource(R.string.meal_analyzing))
                }
                MealUiState.NeedsKey -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.meal_needs_key))
                    Button(onClick = onOpenSettings) { Text(stringResource(R.string.nav_settings)) }
                    OutlinedButton(onClick = vm::analyze) { Text(stringResource(R.string.retry)) }
                }
                is MealUiState.Failed -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.meal_failed, s.message), color = MaterialTheme.colorScheme.error)
                    Button(onClick = vm::analyze) { Text(stringResource(R.string.retry)) }
                }
                is MealUiState.NotFood -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.meal_not_food))
                    if (s.notes.isNotBlank()) Text(s.notes, style = MaterialTheme.typography.bodySmall)
                    HintField(hint, vm)
                }
                is MealUiState.Ready -> ReadyContent(s, hint, vm)
            }
        }
    }
}

@Composable
private fun HintField(hint: String, vm: MealViewModel) {
    OutlinedTextField(
        value = hint,
        onValueChange = { vm.hint.value = it },
        label = { Text(stringResource(R.string.meal_hint)) },
        placeholder = { Text(stringResource(R.string.meal_hint_example)) },
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(onClick = vm::analyze, enabled = hint.isNotBlank()) { Text(stringResource(R.string.meal_reanalyze)) }
}

@Composable
private fun ReadyContent(s: MealUiState.Ready, hint: String, vm: MealViewModel) {
    if (s.dishName.isNotBlank()) Text(s.dishName, style = MaterialTheme.typography.titleLarge)

    s.items.forEach { item -> ItemCard(item, vm) }

    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Meal.entries.forEach { meal ->
            FilterChip(selected = s.meal == meal, onClick = { vm.setMeal(meal) }, label = { Text(stringResource(meal.label())) })
        }
    }

    Text(stringResource(R.string.meal_total), style = MaterialTheme.typography.titleMedium)
    NutrientsCard(s.total)

    if (s.notes.isNotBlank()) Text(s.notes, style = MaterialTheme.typography.bodySmall)
    Text(stringResource(R.string.meal_estimate_disclaimer), style = MaterialTheme.typography.bodySmall)

    HintField(hint, vm)

    vm.targetDate?.let {
        Text(
            stringResource(R.string.adding_to_date, dayLabel(it)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
    Button(onClick = vm::save, enabled = s.canSave, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.add_to_log))
    }
}

@Composable
private fun ItemCard(item: EditableItem, vm: MealViewModel) {
    val low = item.confidence == Confidence.LOW
    Card(
        Modifier.fillMaxWidth(),
        colors = if (low) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer) else CardDefaults.cardColors(),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = item.name,
                    onValueChange = { vm.setItemName(item.id, it) },
                    isError = item.name.isBlank(),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.removeItem(item.id) }) { Icon(Icons.Outlined.Close, stringResource(R.string.remove)) }
            }
            if (item.options.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item.options.forEachIndexed { i, (name, n) ->
                        FilterChip(
                            selected = item.selectedOption == i,
                            onClick = { vm.selectOption(item.id, i) },
                            label = { Text(stringResource(R.string.meal_option, name, n.kcal.roundToInt())) },
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (item.gramsPerPiece != null) {
                    OutlinedTextField(
                        value = item.piecesText,
                        onValueChange = { vm.setItemPieces(item.id, it) },
                        label = { Text(stringResource(R.string.meal_pieces)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(80.dp),
                    )
                }
                OutlinedTextField(
                    value = item.gramsText,
                    onValueChange = { vm.setItemGrams(item.id, it) },
                    label = { Text(stringResource(R.string.product_amount_g)) },
                    isError = item.grams == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.width(110.dp),
                )
                Column {
                    Text(
                        "${item.amount?.kcal?.roundToInt() ?: "—"} ${stringResource(R.string.kcal)}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    item.amount?.let {
                        Text(
                            stringResource(R.string.macros_short, fmt(it.protein), fmt(it.fat), fmt(it.carbs)),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            if (low) {
                Text(
                    stringResource(R.string.meal_low_confidence),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Start,
                )
            }
        }
    }
}
