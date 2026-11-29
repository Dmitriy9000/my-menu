package app.mymenu.ui.body

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.BluetoothConnected
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.MonitorWeight
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.mymenu.R
import app.mymenu.data.scale.ScaleError
import app.mymenu.data.scale.ScaleState
import app.mymenu.domain.BodyMeasurement

/** Step-by-step Bluetooth measurement progress: search → connect → measure → saved. */
@Composable
fun MeasureSheet(
    state: ScaleState,
    latest: BodyMeasurement?,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onSimulate: (() -> Unit)?,
) {
    val step = when (state) {
        ScaleState.Searching -> 0
        is ScaleState.Connecting, ScaleState.SendingProfile -> 1
        ScaleState.Measuring -> 2
        is ScaleState.Done -> 3
        else -> -1
    }
    val icon = when (state) {
        ScaleState.Idle, ScaleState.Searching -> Icons.Outlined.Bluetooth
        is ScaleState.Connecting, ScaleState.SendingProfile -> Icons.Outlined.BluetoothConnected
        ScaleState.Measuring -> Icons.Outlined.MonitorWeight
        is ScaleState.Done -> Icons.Outlined.CheckCircle
        is ScaleState.Failed -> Icons.Outlined.ErrorOutline
    }
    val title = stringResource(
        when (state) {
            ScaleState.Idle, ScaleState.Searching -> R.string.sheet_searching_title
            is ScaleState.Connecting -> R.string.sheet_connecting_title
            ScaleState.SendingProfile -> R.string.sheet_connected_title
            ScaleState.Measuring -> R.string.sheet_measuring_title
            is ScaleState.Done -> R.string.sheet_done_title
            is ScaleState.Failed -> R.string.sheet_failed_title
        },
    )
    val body = when (state) {
        ScaleState.Idle, ScaleState.Searching -> stringResource(R.string.sheet_searching_body)
        is ScaleState.Connecting ->
            if (state.attempt > 1) stringResource(R.string.sheet_connecting_attempt, state.attempt)
            else stringResource(R.string.sheet_connecting_body)
        ScaleState.SendingProfile -> stringResource(R.string.sheet_connected_body)
        ScaleState.Measuring -> stringResource(R.string.sheet_measuring_body)
        is ScaleState.Done -> stringResource(R.string.sheet_done_body)
        is ScaleState.Failed -> stringResource(state.error.message()) + (state.detail?.let { " ($it)" } ?: "")
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val pulsing = state is ScaleState.Searching || state is ScaleState.Connecting || state is ScaleState.Measuring
        val pulse = rememberInfiniteTransition(label = "pulse").animateFloat(
            initialValue = 1f,
            targetValue = if (pulsing) 1.12f else 1f,
            animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
            label = "scale",
        )
        val failed = state is ScaleState.Failed
        Box(
            Modifier.size(88.dp).scale(pulse.value).background(
                if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                CircleShape,
            ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon, null, Modifier.size(40.dp),
                tint = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)

        if (step >= 0) {
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) { i ->
                    Box(
                        Modifier.width(if (i == step) 28.dp else 8.dp).height(8.dp).background(
                            if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            CircleShape,
                        ),
                    )
                }
            }
        }

        if (state is ScaleState.Done && latest != null) {
            val kg = stringResource(R.string.unit_kg)
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                SheetStat(stringResource(R.string.body_weight), latest.weight.fmt(1), kg)
                latest.pbf?.let { SheetStat(stringResource(R.string.metric_body_fat), it.fmt(1), "%") }
                latest.smm?.let { SheetStat(stringResource(R.string.metric_smm), it.fmt(1), kg) }
            }
        }

        Spacer(Modifier.height(28.dp))
        when (state) {
            is ScaleState.Failed -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onClose) { Text(stringResource(R.string.close)) }
                Button(onClick = onRetry) { Text(stringResource(R.string.try_again)) }
            }
            is ScaleState.Done -> Button(onClick = onClose, Modifier.fillMaxWidth()) { Text(stringResource(R.string.done)) }
            else -> OutlinedButton(onClick = onClose) { Text(stringResource(android.R.string.cancel)) }
        }
        if (onSimulate != null && state !is ScaleState.Done) {
            TextButton(onClick = onSimulate) { Text(stringResource(R.string.simulate)) }
        }
    }
}

@Composable
private fun SheetStat(label: String, value: String, unit: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(" $unit", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp))
        }
    }
}

private fun ScaleError.message(): Int = when (this) {
    ScaleError.BLUETOOTH_OFF -> R.string.scale_err_bluetooth_off
    ScaleError.NOT_FOUND -> R.string.scale_err_not_found
    ScaleError.SCAN_FAILED -> R.string.scale_err_scan
    ScaleError.CONNECT_FAILED -> R.string.scale_err_connect
    ScaleError.NO_RESPONSE -> R.string.scale_err_no_response
    ScaleError.TIMEOUT -> R.string.scale_err_timeout
    ScaleError.DISCONNECTED -> R.string.scale_err_disconnected
    ScaleError.NOT_H20 -> R.string.scale_err_not_h20
    ScaleError.READ_ERROR -> R.string.scale_err_read
}
