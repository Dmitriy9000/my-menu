package app.mymenu.ui.common

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.mymenu.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val zone: ZoneId get() = ZoneId.systemDefault()

fun LocalDate.startMillis(): Long = atStartOfDay(zone).toInstant().toEpochMilli()

fun Long.toLocalDateTime(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(this), zone)

fun LocalDateTime.toMillis(): Long = atZone(zone).toInstant().toEpochMilli()

/** "Today", "Yesterday", or a localized "Fri, 28 November" (year added when it isn't the current one). */
@Composable
fun dayLabel(date: LocalDate): String {
    val today = LocalDate.now(zone)
    return when (date) {
        today -> stringResource(R.string.today)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> {
            val locale = LocalConfiguration.current.locales[0]
            val pattern = if (date.year == today.year) "EEE, d MMMM" else "EEE, d MMMM yyyy"
            DateTimeFormatter.ofPattern(pattern, locale).format(date)
        }
    }
}

/** Respects the device's 12/24-hour setting. */
@Composable
fun timeLabel(time: LocalTime): String {
    val is24 = DateFormat.is24HourFormat(LocalContext.current)
    val locale = LocalConfiguration.current.locales[0]
    return DateTimeFormatter.ofPattern(if (is24) "HH:mm" else "h:mm a", locale).format(time)
}
