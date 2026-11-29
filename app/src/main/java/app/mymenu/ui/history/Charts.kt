package app.mymenu.ui.history

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.mymenu.domain.DayStat
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One bar per day with the calorie goal as a dashed line. Bars over the goal use the error
 * color; empty days are left blank. [label] returns the x-axis text for a day, or null to skip it.
 */
@Composable
fun CalorieBars(
    days: List<DayStat>,
    goal: Int,
    label: (LocalDate) -> String?,
    onDayClick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bar = MaterialTheme.colorScheme.primary
    val over = MaterialTheme.colorScheme.error
    val goalColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val max = maxOf(goal.toDouble(), days.maxOfOrNull { it.nutrients.kcal } ?: 0.0) * 1.1

    Canvas(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .pointerInput(days) {
                detectTapGestures { pos ->
                    val slot = size.width / days.size.coerceAtLeast(1)
                    days.getOrNull((pos.x / slot).toInt())?.let { onDayClick(it.date) }
                }
            },
    ) {
        if (days.isEmpty() || max <= 0) return@Canvas
        val labelHeight = 18.dp.toPx()
        val chartHeight = size.height - labelHeight
        val slot = size.width / days.size
        val barWidth = (slot * 0.62f).coerceAtMost(28.dp.toPx())
        fun y(v: Double) = (chartHeight * (1 - v / max)).toFloat()

        days.forEachIndexed { i, d ->
            val x = i * slot + (slot - barWidth) / 2
            if (d.logged) {
                val top = y(d.nutrients.kcal)
                drawRoundRect(
                    color = if (d.nutrients.kcal > goal) over else bar,
                    topLeft = Offset(x, top),
                    size = Size(barWidth, (chartHeight - top).coerceAtLeast(2.dp.toPx())),
                    cornerRadius = CornerRadius(4.dp.toPx()),
                )
            }
            label(d.date)?.let { text ->
                val t = measurer.measure(text, labelStyle)
                drawText(t, topLeft = Offset(i * slot + (slot - t.size.width) / 2, size.height - t.size.height))
            }
        }
        val gy = y(goal.toDouble())
        drawLine(
            goalColor, Offset(0f, gy), Offset(size.width, gy),
            strokeWidth = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
        )
    }
}

/**
 * Values over time across [startMillis]..[endMillis], with min/mid/max labels on the left.
 * [selected] highlights one point; [onPointClick] gets the index of the point nearest a tap.
 */
@Composable
fun TrendLine(
    points: List<Pair<Long, Double>>,
    startMillis: Long,
    endMillis: Long,
    decimals: Int,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    onPointClick: ((Int) -> Unit)? = null,
) {
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    if (points.isEmpty()) return
    val minV = points.minOf { it.second }
    val maxV = points.maxOf { it.second }
    val pad = ((maxV - minV) * 0.2).coerceAtLeast(0.5)
    val lo = minV - pad
    val hi = maxV + pad

    val tap = if (onPointClick == null) Modifier else Modifier.pointerInput(points, startMillis, endMillis) {
        detectTapGestures { pos ->
            val left = 44.dp.toPx()
            val w = size.width - left
            fun x(t: Long) = left + if (endMillis == startMillis) w / 2 else (t - startMillis).toFloat() / (endMillis - startMillis) * w
            points.indices.minByOrNull { abs(x(points[it].first) - pos.x) }?.let(onPointClick)
        }
    }
    Canvas(modifier.fillMaxWidth().height(160.dp).then(tap)) {
        val left = 44.dp.toPx()
        val w = size.width - left
        val h = size.height
        fun x(t: Long) = left + if (endMillis == startMillis) w / 2 else (t - startMillis).toFloat() / (endMillis - startMillis) * w
        fun y(v: Double) = (h * (1 - (v - lo) / (hi - lo))).toFloat()

        for (i in 0..2) {
            val v = lo + (hi - lo) * i / 2
            val yy = y(v)
            drawLine(grid, Offset(left, yy), Offset(size.width, yy), strokeWidth = 1.dp.toPx())
            val t = measurer.measure(String.format(Locale.getDefault(), "%.${decimals}f", v), labelStyle)
            drawText(t, topLeft = Offset(0f, (yy - t.size.height / 2).coerceIn(0f, h - t.size.height)))
        }
        if (points.size >= 2) {
            val path = Path()
            points.forEachIndexed { i, (t, v) -> if (i == 0) path.moveTo(x(t), y(v)) else path.lineTo(x(t), y(v)) }
            val fill = Path().apply {
                addPath(path)
                lineTo(x(points.last().first), h); lineTo(x(points.first().first), h); close()
            }
            drawPath(fill, Brush.verticalGradient(listOf(line.copy(alpha = 0.2f), Color.Transparent), endY = h))
            drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Dots only while they stay readable; a long history is just the line.
        if (points.size <= 40) points.forEach { (t, v) -> drawCircle(line, 4.dp.toPx(), Offset(x(t), y(v))) }
        selected?.let(points::getOrNull)?.let { (t, v) ->
            drawLine(grid, Offset(x(t), 0f), Offset(x(t), h), strokeWidth = 1.dp.toPx())
            drawCircle(line, 6.dp.toPx(), Offset(x(t), y(v)))
            drawCircle(Color.White, 3.dp.toPx(), Offset(x(t), y(v)))
        }
    }
}

internal fun Double.round1(): String = String.format(Locale.getDefault(), "%.1f", this)
internal fun Double.pct(): String = "${(this * 100).roundToInt()}%"
