package app.mymenu.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PeriodStatsTest {
    private val mon = LocalDate.of(2026, 11, 23)

    @Test fun `every day gets a slot, averages over logged days only`() {
        val entries = listOf(
            mon to Nutrients(kcal = 1500.0, protein = 100.0),
            mon to Nutrients(kcal = 500.0, protein = 20.0),
            mon.plusDays(2) to Nutrients(kcal = 1800.0, protein = 90.0),
        )
        val s = PeriodStats.compute(entries, mon, mon.plusDays(6), kcalGoal = 1900)
        assertEquals(7, s.days.size)
        assertEquals(2, s.loggedDays)
        assertEquals(2000.0, s.days[0].nutrients.kcal, 1e-9)
        assertEquals(1900.0, s.average.kcal, 1e-9) // (2000 + 1800) / 2
        assertEquals(105.0, s.average.protein, 1e-9)
        assertEquals(1, s.daysOverGoal)
    }

    @Test fun `energy split`() {
        val s = PeriodStats.compute(listOf(mon to Nutrients(kcal = 0.0, protein = 25.0, fat = 0.0, carbs = 75.0)), mon, mon, 2000)
        val (p, f, c) = s.energySplit!!
        assertEquals(0.25, p, 1e-9); assertEquals(0.0, f, 1e-9); assertEquals(0.75, c, 1e-9)
    }

    @Test fun `empty period`() {
        val s = PeriodStats.compute(emptyList(), mon, mon.plusDays(6), 2000)
        assertEquals(0, s.loggedDays)
        assertNull(s.energySplit)
    }
}
