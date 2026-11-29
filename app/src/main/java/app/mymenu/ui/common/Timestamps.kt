package app.mymenu.ui.common

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** When logging to a diary day: now if it's today, otherwise the current time of day on that date. */
fun entryTimestamp(epochDay: Long): Long {
    val date = LocalDate.ofEpochDay(epochDay)
    return if (date == LocalDate.now(zone)) System.currentTimeMillis()
    else LocalDateTime.of(date, LocalTime.now()).toMillis()
}

/** The day being logged to, or null when it's today. */
fun pastDayOrNull(epochDay: Long): LocalDate? = LocalDate.ofEpochDay(epochDay).takeIf { it != LocalDate.now(zone) }
