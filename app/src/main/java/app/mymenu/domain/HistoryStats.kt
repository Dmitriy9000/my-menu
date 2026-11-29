package app.mymenu.domain

import java.time.LocalDate

data class DayStat(val date: LocalDate, val nutrients: Nutrients, val entries: Int) {
    val logged get() = entries > 0
}

data class PeriodStats(
    val days: List<DayStat>,
    /** Averages over days that have at least one entry. */
    val average: Nutrients,
    val loggedDays: Int,
    val daysOverGoal: Int,
) {
    /** Share of energy from protein, fat and carbs (4/9/4 kcal per g), each 0..1. */
    val energySplit: Triple<Double, Double, Double>? get() {
        val p = average.protein * 4
        val f = average.fat * 9
        val c = average.carbs * 4
        val sum = p + f + c
        return if (sum <= 0) null else Triple(p / sum, f / sum, c / sum)
    }

    companion object {
        /**
         * Groups (date, nutrients) pairs into one [DayStat] per day from [start] to [end] inclusive,
         * including empty days, so charts have a slot for every day.
         */
        fun compute(entries: List<Pair<LocalDate, Nutrients>>, start: LocalDate, end: LocalDate, kcalGoal: Int): PeriodStats {
            val byDay = entries.groupBy({ it.first }, { it.second })
            val days = generateSequence(start) { it.plusDays(1) }.takeWhile { it <= end }.map { d ->
                val list = byDay[d].orEmpty()
                DayStat(d, list.total(), list.size)
            }.toList()
            val logged = days.filter { it.logged }
            return PeriodStats(
                days = days,
                average = if (logged.isEmpty()) Nutrients.ZERO else logged.map { it.nutrients }.total().scaled(1.0 / logged.size),
                loggedDays = logged.size,
                daysOverGoal = logged.count { it.nutrients.kcal > kcalGoal },
            )
        }
    }
}
