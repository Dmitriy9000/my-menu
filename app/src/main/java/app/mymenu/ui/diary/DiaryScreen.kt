package app.mymenu.ui.diary

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import app.mymenu.R
import coil3.compose.AsyncImage
import java.io.File
import app.mymenu.data.db.LogEntryEntity
import app.mymenu.domain.Nutrients
import app.mymenu.domain.total
import app.mymenu.ui.common.DayPickerDialog
import app.mymenu.ui.common.dayLabel
import app.mymenu.ui.common.fmt
import app.mymenu.ui.common.label
import app.mymenu.ui.common.timeLabel
import app.mymenu.ui.common.toLocalDateTime
import app.mymenu.ui.common.zone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.roundToInt

@Composable
fun DiaryScreen(
    onScan: (LocalDate) -> Unit,
    onEditEntry: (Long) -> Unit,
    onAddManually: (LocalDate) -> Unit,
    vm: DiaryViewModel = hiltViewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val selecting = selected.isNotEmpty()
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var microsExpanded by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    LaunchedEffect(Unit) {
        vm.copied.collect { n -> snackbar.showSnackbar(resources.getQuantityString(R.plurals.copied_to_today, n, n)) }
    }
    BackHandler(enabled = selecting) { vm.clearSelection() }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // Bottom padding keeps the last entry clear of the FAB.
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                if (selecting) {
                    SelectionBar(selected.size, onCopy = vm::copySelectedToToday, onCancel = vm::clearSelection)
                } else {
                    DateBar(
                        date = state.date,
                        onPrev = { vm.shiftDay(-1) },
                        onNext = { vm.shiftDay(1) },
                        onPick = { pickingDate = true },
                    )
                }
            }
            item { SummaryCard(state) }
            if (state.total.micros.any { it.value > 0 }) {
                item { MicrosCard(state.total, microsExpanded) { microsExpanded = !microsExpanded } }
            }
            if (state.loaded && state.meals.isEmpty()) {
                item {
                    Text(
                        stringResource(R.string.diary_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
            }
            state.meals.forEach { (meal, entries) ->
                item(key = "header-$meal") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            // While selecting, tapping a meal header selects the whole meal.
                            .clickable(enabled = selecting) { vm.toggleAll(entries.map { it.id }) }
                            .padding(top = 12.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(stringResource(meal.label()), style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${entries.map { it.nutrients }.total().kcal.roundToInt()} ${stringResource(R.string.kcal)}",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                items(entries, key = { it.id }) { entry ->
                    EntryRow(
                        entry = entry,
                        selecting = selecting,
                        selected = entry.id in selected,
                        onClick = { if (selecting) vm.toggle(entry.id) else onEditEntry(entry.id) },
                        onLongClick = { vm.toggle(entry.id) },
                    )
                }
            }
            if (!selecting && state.meals.isNotEmpty()) {
                item(key = "copy-hint") {
                    Text(
                        stringResource(R.string.copy_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        // Side by side, so they cover less of the list than a stack would.
        if (!selecting) Row(
            Modifier.align(Alignment.BottomEnd).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SmallFloatingActionButton(onClick = { onAddManually(state.date) }) {
                Icon(Icons.Outlined.EditNote, contentDescription = stringResource(R.string.add_manually))
            }
            ExtendedFloatingActionButton(
                onClick = { onScan(state.date) },
                icon = { Icon(Icons.Outlined.QrCodeScanner, contentDescription = null) },
                text = { Text(stringResource(R.string.scan)) },
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }

    if (pickingDate) {
        DayPickerDialog(
            initial = state.date,
            onDismiss = { pickingDate = false },
            onPicked = { vm.setDate(it); pickingDate = false },
        )
    }
}

@Composable
private fun DateBar(date: LocalDate, onPrev: () -> Unit, onNext: () -> Unit, onPick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_day))
        }
        TextButton(onClick = onPick, modifier = Modifier.weight(1f)) {
            Text(dayLabel(date), style = MaterialTheme.typography.titleLarge)
        }
        // No browsing into the future: there's nothing to log there yet.
        IconButton(onClick = onNext, enabled = date < LocalDate.now(zone)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_day))
        }
    }
}

@Composable
private fun SummaryCard(state: DiaryUiState) {
    val goals = state.goals
    val total = state.total
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val eaten = total.kcal.roundToInt()
            val left = goals.kcal - eaten
            Text(stringResource(R.string.kcal_of_goal, eaten, goals.kcal), style = MaterialTheme.typography.headlineSmall)
            LinearProgressIndicator(
                progress = { fraction(total.kcal, goals.kcal.toDouble()) },
                modifier = Modifier.fillMaxWidth(),
                color = barColor(total.kcal > goals.kcal),
            )
            Text(
                if (left >= 0) stringResource(R.string.kcal_left, left) else stringResource(R.string.kcal_over, -left),
                style = MaterialTheme.typography.bodyMedium,
            )
            MacroRow(R.string.protein, total.protein, goals.proteinG)
            MacroRow(R.string.fat, total.fat, goals.fatG)
            MacroRow(R.string.carbs, total.carbs, goals.carbsG)
        }
    }
}

@Composable
private fun MacroRow(@StringRes label: Int, value: Double, goal: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.grams_of_goal, value.roundToInt(), goal), style = MaterialTheme.typography.bodyMedium)
        }
        LinearProgressIndicator(
            progress = { fraction(value, goal.toDouble()) },
            modifier = Modifier.fillMaxWidth(),
            color = barColor(value > goal),
        )
    }
}

/** Day totals of micronutrients as % of daily value. Only products that report them contribute. */
@Composable
private fun MicrosCard(total: Nutrients, expanded: Boolean, onToggle: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.micros_title), style = MaterialTheme.typography.titleMedium)
                Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
            }
            AnimatedVisibility(expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.micros_partial), style = MaterialTheme.typography.bodySmall)
                    total.micros.entries.filter { it.value > 0 }.sortedBy { it.key.ordinal }.forEach { (micro, value) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(micro.label()), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "${fmt(value)} ${stringResource(micro.unit.label())} · ${(value / micro.dailyValue * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { fraction(value, micro.dailyValue) },
                                modifier = Modifier.fillMaxWidth(),
                                // Sodium and cholesterol are limits: show them in the error color.
                                color = if (micro.isLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionBar(count: Int, onCopy: () -> Unit, onCancel: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onCancel) { Icon(Icons.Outlined.Close, stringResource(android.R.string.cancel)) }
        Text(
            pluralStringResource(R.plurals.selected_count, count, count),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        Button(onClick = onCopy) {
            Icon(Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
            Text(stringResource(R.string.copy_to_today), Modifier.padding(start = 8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(entry: LogEntryEntity, selecting: Boolean, selected: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(entry.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(stringResource(R.string.entry_time_grams, timeLabel(entry.timestamp.toLocalDateTime().toLocalTime()), fmt(entry.grams)))
        },
        leadingContent = if (selecting) {
            { Checkbox(checked = selected, onCheckedChange = null) }
        } else entry.photoUri?.let { path ->
            {
                AsyncImage(
                    model = File(path),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                )
            }
        },
        trailingContent = {
            Text("${entry.nutrients.kcal.roundToInt()} ${stringResource(R.string.kcal)}", style = MaterialTheme.typography.bodyLarge)
        },
        colors = if (selected) ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer) else ListItemDefaults.colors(),
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
    )
}

/** Going over a goal shows in the error color. */
@Composable
private fun barColor(over: Boolean) = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

private fun fraction(value: Double, goal: Double): Float =
    if (goal <= 0) 0f else (value / goal).toFloat().coerceIn(0f, 1f)
