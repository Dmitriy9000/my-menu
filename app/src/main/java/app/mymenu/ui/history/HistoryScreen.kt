package app.mymenu.ui.history

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mymenu.R
import app.mymenu.ui.body.BodySeries
import app.mymenu.domain.BodyMeasurement
import app.mymenu.ui.common.fmt
import app.mymenu.ui.common.label
import app.mymenu.ui.common.startMillis
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun HistoryScreen(onOpenDiary: () -> Unit, vm: HistoryViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val s = state ?: return
    val locale = LocalConfiguration.current.locales[0]

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = s.period == Period.WEEK, onClick = { vm.setPeriod(Period.WEEK) }, label = { Text(stringResource(R.string.period_week)) })
            FilterChip(selected = s.period == Period.MONTH, onClick = { vm.setPeriod(Period.MONTH) }, label = { Text(stringResource(R.string.period_month)) })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.shift(-1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.previous_period)) }
            Text(periodLabel(s, locale), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            IconButton(onClick = { vm.shift(1) }, enabled = s.canGoForward) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_period))
            }
        }

        CaloriesCard(s, locale) { date -> vm.openDay(date); onOpenDiary() }
        if (s.stats.loggedDays > 0) MacrosCard(s)
        BodyCard(s)
        if (s.micros.isNotEmpty()) MicrosCard(s)
    }
}

private fun periodLabel(s: HistoryUiState, locale: java.util.Locale): String = when (s.period) {
    Period.WEEK -> {
        val sameMonth = s.start.month == s.end.month
        val startFmt = DateTimeFormatter.ofPattern(if (sameMonth) "d" else "d MMM", locale)
        "${startFmt.format(s.start)} – ${DateTimeFormatter.ofPattern("d MMM", locale).format(s.end)}"
    }
    Period.MONTH -> DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(s.start).replaceFirstChar { it.uppercase(locale) }
}

@Composable
private fun CaloriesCard(s: HistoryUiState, locale: java.util.Locale, onDayClick: (LocalDate) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.history_calories), style = MaterialTheme.typography.titleMedium)
            if (s.stats.loggedDays == 0) {
                Text(stringResource(R.string.history_no_entries), style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(
                    stringResource(R.string.history_avg_kcal, s.stats.average.kcal.roundToInt(), s.goals.kcal),
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
            CalorieBars(
                days = s.stats.days,
                goal = s.goals.kcal,
                label = { d ->
                    when (s.period) {
                        Period.WEEK -> d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
                        Period.MONTH -> d.dayOfMonth.takeIf { it == 1 || it % 5 == 0 }?.toString()
                    }
                },
                onDayClick = onDayClick,
            )
            Text(
                stringResource(R.string.history_days_logged, s.stats.loggedDays, s.stats.days.size, s.stats.daysOverGoal),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(stringResource(R.string.history_tap_day), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MacrosCard(s: HistoryUiState) {
    val avg = s.stats.average
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.history_macros), style = MaterialTheme.typography.titleMedium)
            MacroAverage(R.string.protein, avg.protein, s.goals.proteinG)
            MacroAverage(R.string.fat, avg.fat, s.goals.fatG)
            MacroAverage(R.string.carbs, avg.carbs, s.goals.carbsG)
            s.stats.energySplit?.let { (p, f, c) ->
                Text(stringResource(R.string.history_energy_split, p.pct(), f.pct(), c.pct()), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MacroAverage(@StringRes label: Int, value: Double, goal: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.grams_of_goal, value.roundToInt(), goal), style = MaterialTheme.typography.bodyMedium)
        }
        LinearProgressIndicator(
            progress = { if (goal <= 0) 0f else (value / goal).toFloat().coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            color = if (value > goal) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun BodyCard(s: HistoryUiState) {
    var series by rememberSaveable { mutableStateOf(BodySeries.WEIGHT) }
    // Only offer composition series when there's composition data in the period.
    val available = BodySeries.entries.filter { b -> s.body.any { b.pick(it) != null } }
    val selected = if (series in available) series else BodySeries.WEIGHT
    val points = s.body.mapNotNull { m -> selected.pick(m)?.let { m.timestamp to it } }
    val unit = stringResource(selected.unit)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.history_body), style = MaterialTheme.typography.titleMedium)
            if (available.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    available.forEach { b ->
                        FilterChip(selected = b == selected, onClick = { series = b }, label = { Text(stringResource(b.label)) })
                    }
                }
            }
            if (points.isEmpty()) {
                Text(stringResource(R.string.history_no_weighins), style = MaterialTheme.typography.bodyMedium)
            } else {
                val last = points.last().second
                // Change across the period: from the last value before it, or else the first inside it.
                val baseline = s.bodyBefore?.let(selected.pick) ?: points.first().second.takeIf { points.size > 1 }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${String.format(java.util.Locale.getDefault(), "%.${selected.decimals}f", last)} $unit", style = MaterialTheme.typography.headlineSmall)
                    baseline?.let {
                        val d = last - it
                        Text(
                            if (abs(d) < 0.05) stringResource(R.string.no_change) else (if (d > 0) "▲ " else "▼ ") + abs(d).round1() + " " + unit,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                TrendLine(points, s.start.startMillis(), s.end.plusDays(1).startMillis(), selected.decimals)
            }
        }
    }
}

@Composable
private fun MicrosCard(s: HistoryUiState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.history_micros), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.history_micros_hint), style = MaterialTheme.typography.bodySmall)
            s.micros.forEach { (micro, pct) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(stringResource(micro.label()), style = MaterialTheme.typography.bodyMedium)
                        Text("${pct.roundToInt()}%", style = MaterialTheme.typography.bodyMedium)
                    }
                    LinearProgressIndicator(
                        progress = { (pct / 100).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = when {
                            micro.isLimit && pct > 100 -> MaterialTheme.colorScheme.error
                            !micro.isLimit && pct < 50 -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
        }
    }
}
