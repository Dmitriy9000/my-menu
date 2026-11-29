package app.mymenu.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NutrientsTest {
    private val yogurtPer100g = Nutrients(
        kcal = 60.0, protein = 5.0, fat = 2.5, carbs = 4.0,
        sugar = 4.0, micros = mapOf(Micronutrient.CALCIUM to 120.0),
    )

    @Test fun `forGrams scales per-100g values`() {
        val n = yogurtPer100g.forGrams(250.0)
        assertEquals(150.0, n.kcal, 1e-9)
        assertEquals(12.5, n.protein, 1e-9)
        assertEquals(10.0, n.sugar!!, 1e-9)
        assertEquals(300.0, n.micros[Micronutrient.CALCIUM]!!, 1e-9)
        assertNull("unreported stays unreported", n.fiber)
    }

    @Test fun `plus treats a missing optional value as zero only if the other side has it`() {
        val sum = yogurtPer100g + Nutrients(kcal = 100.0, fiber = 3.0, micros = mapOf(Micronutrient.IRON to 2.0))
        assertEquals(160.0, sum.kcal, 1e-9)
        assertEquals(4.0, sum.sugar!!, 1e-9)
        assertEquals(3.0, sum.fiber!!, 1e-9)
        assertNull(sum.salt)
        assertEquals(mapOf(Micronutrient.CALCIUM to 120.0, Micronutrient.IRON to 2.0), sum.micros)
    }

    @Test fun `total of empty list is zero`() {
        assertEquals(Nutrients.ZERO, emptyList<Nutrients>().total())
    }
}
