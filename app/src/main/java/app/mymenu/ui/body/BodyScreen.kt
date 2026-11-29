package app.mymenu.ui.body

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.ui.platform.LocalConfiguration
import app.mymenu.ui.common.startMillis
import app.mymenu.ui.history.TrendLine
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mymenu.BuildConfig
import app.mymenu.R
import app.mymenu.data.scale.ScaleState
import app.mymenu.domain.BodyMeasurement
import app.mymenu.domain.BodySource
import app.mymenu.ui.common.dayLabel
import app.mymenu.ui.common.timeLabel
import app.mymenu.ui.common.toLocalDateTime
import app.mymenu.ui.common.zone
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs

internal fun Double.fmt(decimals: Int = 1): String = String.format(Locale.getDefault(), "%.${decimals}f", this)

private val blePermissions = arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BodyScreen(onOpenSettings: () -> Unit, vm: BodyViewModel = hiltViewModel()) {
    val measurements by vm.measurements.collectAsStateWithLifecycle()
    val settings by vm.appSettings.collectAsStateWithLifecycle()
    val scale by vm.scaleState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var sheetOpen by rememberSaveable { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<BodyMeasurement?>(null) }
    var openedAt by rememberSaveable { mutableStateOf<Long?>(null) }

    val profileNeeded = stringResource(R.string.profile_needed)
    val settingsLabel = stringResource(R.string.nav_settings)
    val btNeeded = stringResource(R.string.bt_permission_needed)

    fun begin() {
        vm.startMeasurement()
        sheetOpen = true
    }
    val enableBt = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (vm.isBluetoothOn) begin()
    }
    fun beginIfBluetoothOn() {
        if (vm.isBluetoothOn) begin() else enableBt.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
    }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.all { it }) beginIfBluetoothOn() else scope.launch { snackbar.showSnackbar(btNeeded) }
    }
    fun onMeasure() {
        if (settings?.body?.isComplete != true) {
            scope.launch {
                if (snackbar.showSnackbar(profileNeeded, actionLabel = settingsLabel) == SnackbarResult.ActionPerformed) onOpenSettings()
            }
            return
        }
        val granted = blePermissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
        if (granted) beginIfBluetoothOn() else permissions.launch(blePermissions)
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(vm::exportCsv)
    }

    val list = measurements ?: return
    val latest = list.firstOrNull()
    val previous = list.getOrNull(1)
    // Composition comes from the most recent scale measurement, even if a manual weight is newer.
    val composition = list.firstOrNull { it.hasComposition }
    val profileHeight = settings?.body?.heightCm

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.body_title), style = MaterialTheme.typography.headlineMedium)
                        Text(
                            latest?.let { whenLabel(it.timestamp) } ?: stringResource(R.string.body_no_measurements),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (list.isNotEmpty()) {
                        IconButton(onClick = { exporter.launch("my-body-${LocalDate.now(zone)}.csv") }) {
                            Icon(Icons.Outlined.FileDownload, stringResource(R.string.export_csv))
                        }
                    }
                }
            }
            if (latest == null) {
                item { EmptyState() }
            } else {
                item { WeightHero(latest, previous) }
                if (list.size > 1) item { TrendsCard(list, onOpen = { openedAt = it.timestamp }) }
                if (composition != null) {
                    val prevComposition = list.filter { it.hasComposition }.getOrNull(1)
                    if (composition !== latest) {
                        item {
                            Text(
                                stringResource(R.string.composition_from, whenLabel(composition.timestamp)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    val metrics = metrics(composition, prevComposition, profileHeight)
                    items(metrics.chunked(2)) { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { MetricCard(it, Modifier.weight(1f)) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    if ((composition["LT"] ?: 0.0) > 0) item { SegmentalCard(composition) }
                }
                item {
                    Text(
                        stringResource(R.string.measurements_title),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(list, key = { it.timestamp }) { m -> MeasurementRow(m) { openedAt = m.timestamp } }
                composition?.serial?.let {
                    item {
                        Text(
                            stringResource(R.string.scale_serial, it),
                            Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Row(
            Modifier.align(Alignment.BottomEnd).padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExtendedFloatingActionButton(
                onClick = ::onMeasure,
                icon = { Icon(Icons.Filled.Bluetooth, null) },
                text = { Text(stringResource(R.string.measure)) },
            )
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
    }

    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = {
                if (scale !is ScaleState.Done) vm.cancelMeasurement()
                sheetOpen = false
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            MeasureSheet(
                state = scale,
                latest = latest,
                onRetry = vm::startMeasurement,
                onClose = {
                    if (scale !is ScaleState.Done) vm.cancelMeasurement()
                    sheetOpen = false
                },
                onSimulate = if (BuildConfig.DEBUG) vm::simulate else null,
            )
        }
    }

    openedAt?.let { at ->
        val index = list.indexOfFirst { it.timestamp == at }
        if (index < 0) {
            openedAt = null
        } else {
            ModalBottomSheet(onDismissRequest = { openedAt = null }) {
                val m = list[index]
                // Compare with the next older measurement (and the next older one with composition).
                val older = list.drop(index + 1)
                MeasurementDetails(
                    m = m,
                    previous = older.firstOrNull(),
                    previousComposition = older.firstOrNull { it.hasComposition },
                    profileHeight = profileHeight,
                    onDelete = { pendingDelete = m },
                )
            }
        }
    }

    pendingDelete?.let { m ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.delete_measurement_confirm)) },
            text = { Text("${whenLabel(m.timestamp)} · ${m.weight.fmt(1)} ${stringResource(R.string.unit_kg)}") },
            confirmButton = {
                TextButton(onClick = { vm.delete(m); pendingDelete = null; openedAt = null }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
internal fun whenLabel(timestamp: Long): String {
    val at = timestamp.toLocalDateTime()
    return "${dayLabel(at.toLocalDate())} · ${timeLabel(at.toLocalTime())}"
}

@Composable
private fun EmptyState() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Outlined.MonitorWeight, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.body_empty_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.body_empty_steps),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private data class Metric(
    @StringRes val label: Int,
    val value: String,
    @StringRes val unit: Int?,
    val delta: Double?,
    val deltaDecimals: Int = 1,
    /** true: a decrease is good; false: an increase is good; null: neutral. */
    val lowerIsBetter: Boolean?,
    @StringRes val hint: Int? = null,
)

private fun metrics(m: BodyMeasurement, prev: BodyMeasurement?, profileHeight: Double?): List<Metric> = buildList {
    m.pbf?.let { add(Metric(R.string.metric_body_fat, it.fmt(1), R.string.unit_percent, prev?.pbf?.let { p -> it - p }, lowerIsBetter = true)) }
    m.smm?.let { add(Metric(R.string.metric_smm, it.fmt(1), R.string.unit_kg, prev?.smm?.let { p -> it - p }, lowerIsBetter = false)) }
    m.fatMass?.let { add(Metric(R.string.metric_fat_mass, it.fmt(1), R.string.unit_kg, prev?.fatMass?.let { p -> it - p }, lowerIsBetter = true)) }
    m.visceral?.let {
        add(Metric(R.string.metric_visceral, it.fmt(0), R.string.unit_level, prev?.visceral?.let { p -> it - p }, 0, true,
            if (it < 10) R.string.hint_visceral_ok else R.string.hint_visceral_high))
    }
    m.bmi(profileHeight)?.let { add(Metric(R.string.metric_bmi, it.fmt(1), null, prev?.bmi(profileHeight)?.let { p -> it - p }, lowerIsBetter = true)) }
    m.tbw?.let { add(Metric(R.string.metric_tbw, it.fmt(1), R.string.unit_l, prev?.tbw?.let { p -> it - p }, lowerIsBetter = null)) }
    m.bmr?.let { add(Metric(R.string.metric_bmr, it.fmt(0), R.string.kcal, null, lowerIsBetter = null)) }
    m.ecwRatio?.let {
        add(Metric(R.string.metric_ecw, it.fmt(3), null, null, lowerIsBetter = null,
            hint = if (it <= 0.390) R.string.hint_ecw_ok else R.string.hint_ecw_high))
    }
    m.whr?.let { add(Metric(R.string.metric_whr, it.fmt(2), null, prev?.whr?.let { p -> it - p }, 2, true)) }
}

@Composable
private fun DeltaText(delta: Double, unit: String, lowerIsBetter: Boolean?, decimals: Int = 1) {
    if (abs(delta) < 0.05) {
        Text(stringResource(R.string.no_change), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val good = lowerIsBetter?.let { if (it) delta < 0 else delta > 0 }
    val color = when (good) {
        true -> MaterialTheme.colorScheme.primary
        false -> MaterialTheme.colorScheme.error
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val arrow = if (delta > 0) "▲" else "▼"
    Text("$arrow ${abs(delta).fmt(decimals)} $unit".trim(), style = MaterialTheme.typography.labelMedium, color = color)
}

@Composable
private fun WeightHero(latest: BodyMeasurement, previous: BodyMeasurement?) {
    val kg = stringResource(R.string.unit_kg)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.body_weight), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(latest.weight.fmt(1), style = MaterialTheme.typography.displayLarge)
                Text(" $kg", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp))
            }
            if (previous != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DeltaText(latest.weight - previous.weight, kg, lowerIsBetter = null)
                    Text(
                        "  " + stringResource(R.string.body_since, dayLabel(previous.timestamp.toLocalDateTime().toLocalDate())),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val fat = latest.fatMass
            val ffm = latest.fatFreeMass
            if (fat != null && ffm != null && latest.weight > 0) {
                Spacer(Modifier.height(16.dp))
                CompositionBar(ffm / latest.weight)
                Spacer(Modifier.height(6.dp))
                Row {
                    Text(stringResource(R.string.body_lean, ffm.fmt(1)), Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.body_fat_mass_short, fat.fmt(1)),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                }
            }
        }
    }
}

@Composable
private fun CompositionBar(leanShare: Double) {
    val lean = MaterialTheme.colorScheme.primary
    val fat = MaterialTheme.colorScheme.tertiary
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val split = size.width * leanShare.toFloat().coerceIn(0f, 1f)
        val r = size.height / 2
        drawLine(lean, Offset(r, r), Offset(split - 2.dp.toPx(), r), strokeWidth = size.height, cap = StrokeCap.Round)
        drawLine(fat, Offset(split + 2.dp.toPx() + r, r), Offset(size.width - r, r), strokeWidth = size.height, cap = StrokeCap.Round)
    }
}

@Composable
private fun MetricCard(m: Metric, modifier: Modifier) {
    val unit = m.unit?.let { stringResource(it) }.orEmpty()
    Card(modifier) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(m.label), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(m.value, style = MaterialTheme.typography.headlineSmall)
                if (unit.isNotEmpty()) {
                    Text(" $unit", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            when {
                m.delta != null -> DeltaText(m.delta, if (m.unit == R.string.unit_level) "" else unit, m.lowerIsBetter, m.deltaDecimals)
                m.hint != null -> Text(stringResource(m.hint), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> Text(" ", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SegmentalCard(m: BodyMeasurement) {
    val rows = listOf(
        Triple(R.string.seg_right_arm, "LRA", "FRA"), Triple(R.string.seg_left_arm, "LLA", "FLA"),
        Triple(R.string.seg_trunk, "LT", "FT"), Triple(R.string.seg_right_leg, "LRL", "FRL"), Triple(R.string.seg_left_leg, "LLL", "FLL"),
    )
    val kg = stringResource(R.string.unit_kg)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp)) {
            Text(stringResource(R.string.segmental_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(12.dp))
            Row {
                Text("", Modifier.weight(1.4f))
                Text(stringResource(R.string.seg_lean), Modifier.weight(1f), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.seg_fat), Modifier.weight(1f), textAlign = TextAlign.End,
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
            }
            rows.forEachIndexed { i, (name, lean, fat) ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(Modifier.padding(vertical = 10.dp)) {
                    Text(stringResource(name), Modifier.weight(1.4f), style = MaterialTheme.typography.bodyMedium)
                    Text("${(m[lean] ?: 0.0).fmt(1)} $kg", Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                    Text("${(m[fat] ?: 0.0).fmt(1)} $kg", Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MeasurementRow(m: BodyMeasurement, onClick: () -> Unit) {
    val kg = stringResource(R.string.unit_kg)
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    whenLabel(m.timestamp) + if (m.source == BodySource.MANUAL) " · " + stringResource(R.string.manual_weight_label) else "",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    buildString {
                        append("${m.weight.fmt(1)} $kg")
                        m.pbf?.let { append("  ·  ${it.fmt(1)}%") }
                        m.smm?.let { append("  ·  ${it.fmt(1)} $kg") }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MeasurementDetails(
    m: BodyMeasurement,
    previous: BodyMeasurement?,
    previousComposition: BodyMeasurement?,
    profileHeight: Double?,
    onDelete: () -> Unit,
) {
    Column(
        Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(whenLabel(m.timestamp), style = MaterialTheme.typography.titleLarge)
        if (m.source == BodySource.MANUAL) {
            Text(stringResource(R.string.manual_weight_label), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        WeightHero(m, previous)
        if (m.hasComposition) {
            metrics(m, previousComposition, profileHeight).chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { MetricCard(it, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            if ((m["LT"] ?: 0.0) > 0) SegmentalCard(m)
        }
        m.serial?.let {
            Text(stringResource(R.string.scale_serial, it), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedButton(
            onClick = onDelete,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) {
            Icon(Icons.Outlined.Delete, null)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.delete_measurement))
        }
    }
}

private enum class BodyRange(@StringRes val label: Int, val months: Long?) {
    MONTH(R.string.range_1m, 1), QUARTER(R.string.range_3m, 3), YEAR(R.string.range_1y, 12), ALL(R.string.range_all, null),
}

@Composable
private fun TrendsCard(list: List<BodyMeasurement>, onOpen: (BodyMeasurement) -> Unit) {
    var series by rememberSaveable { mutableStateOf(BodySeries.WEIGHT) }
    var range by rememberSaveable { mutableStateOf(BodyRange.QUARTER) }
    var picked by remember(series, range, list) { mutableStateOf<Int?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val axisDate = remember(locale) { DateTimeFormatter.ofPattern("d MMM yyyy", locale) }

    val end = System.currentTimeMillis()
    val start = range.months?.let { LocalDate.now(zone).minusMonths(it).startMillis() } ?: list.last().timestamp
    val inRange = list.filter { it.timestamp >= start }.asReversed() // oldest first
    val available = BodySeries.entries.filter { b -> inRange.any { b.pick(it) != null } }
    val selected = if (series in available) series else BodySeries.WEIGHT
    val picks = inRange.mapNotNull { m -> selected.pick(m)?.let { m to it } }
    val points = picks.map { (m, v) -> m.timestamp to v }
    val unit = stringResource(selected.unit)
    fun Double.f() = fmt(selected.decimals)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.body_trends), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BodyRange.entries.forEach { r ->
                    FilterChip(selected = r == range, onClick = { range = r }, label = { Text(stringResource(r.label)) })
                }
            }
            if (available.size > 1) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    available.forEach { b ->
                        FilterChip(selected = b == selected, onClick = { series = b }, label = { Text(stringResource(b.label)) })
                    }
                }
            }
            if (points.isEmpty()) {
                Text(stringResource(R.string.history_no_weighins), style = MaterialTheme.typography.bodyMedium)
                return@Column
            }
            val pickedPoint = picked?.let(picks::getOrNull)
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (pickedPoint != null) {
                    Text("${pickedPoint.second.f()} $unit", style = MaterialTheme.typography.headlineSmall)
                    Text(whenLabel(pickedPoint.first.timestamp), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val last = points.last().second
                    Text("${last.f()} $unit", style = MaterialTheme.typography.headlineSmall)
                    if (points.size > 1) {
                        val d = last - points.first().second
                        Text(
                            if (abs(d) < 0.05) stringResource(R.string.no_change) else (if (d > 0) "▲ " else "▼ ") + abs(d).f() + " " + unit,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            TrendLine(points, start, end, selected.decimals, selected = picked, onPointClick = { picked = it })
            Row(Modifier.fillMaxWidth().padding(start = 44.dp)) {
                Text(axisDate.format(start.toLocalDateTime()), Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.today), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (pickedPoint != null) {
                TextButton(onClick = { onOpen(pickedPoint.first) }) { Text(stringResource(R.string.open_measurement)) }
            } else {
                Text(stringResource(R.string.trends_hint), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
