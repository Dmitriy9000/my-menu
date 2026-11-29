package app.mymenu.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoalCalculatorTest {
    // A typical InBody result: 78.5 kg, 21 % fat, 175 cm.
    private val scale = BodyMeasurement(0, mapOf(BodyKeys.WEIGHT to 78.5, BodyKeys.PBF to 21.0, BodyKeys.HEIGHT to 175.0), BodySource.SCALE)
    private val profile = BodyProfile(heightCm = 175.0, birthYear = 1990, male = true)

    @Test fun `uses lean mass when composition is known`() {
        val s = GoalCalculator.suggest(scale, profile, 2026, ActivityLevel.LIGHT, WeightGoal.MAINTAIN)!!
        val ffm = 78.5 * (1 - 0.21) // 62.0
        assertTrue(s.fromLeanMass)
        assertEquals(370 + 21.6 * ffm, s.bmr, 1e-6) // ≈ 1710
        assertEquals((s.bmr * 1.375 / 10).toInt() * 10.0, s.goals.kcal.toDouble(), 10.0)
        assertEquals((ffm * 2.2).toInt().toDouble(), s.goals.proteinG.toDouble(), 1.0) // ≈ 136 g
        // Macros add back up to the calories.
        val g = s.goals
        assertEquals(g.kcal.toDouble(), g.proteinG * 4.0 + g.fatG * 9.0 + g.carbsG * 4.0, 15.0)
    }

    @Test fun `goal adjusts calories but not protein`() {
        val keep = GoalCalculator.suggest(scale, profile, 2026, ActivityLevel.MODERATE, WeightGoal.MAINTAIN)!!
        val lose = GoalCalculator.suggest(scale, profile, 2026, ActivityLevel.MODERATE, WeightGoal.LOSE)!!
        assertEquals(keep.goals.kcal * 0.85, lose.goals.kcal.toDouble(), 10.0)
        assertEquals(keep.goals.proteinG, lose.goals.proteinG)
    }

    @Test fun `manual weight falls back to Mifflin-St Jeor`() {
        val manual = BodyMeasurement(0, mapOf(BodyKeys.WEIGHT to 78.5), BodySource.MANUAL)
        val s = GoalCalculator.suggest(manual, profile, 2026, ActivityLevel.SEDENTARY, WeightGoal.MAINTAIN)!!
        assertFalse(s.fromLeanMass)
        assertEquals(10 * 78.5 + 6.25 * 175 - 5 * 36 + 5, s.bmr, 1e-6)
        assertEquals((78.5 * 1.6).toInt().toDouble(), s.goals.proteinG.toDouble(), 1.0)
    }

    @Test fun `not enough data`() {
        val manual = BodyMeasurement(0, mapOf(BodyKeys.WEIGHT to 80.0), BodySource.MANUAL)
        assertNull(GoalCalculator.suggest(manual, BodyProfile(), 2026, ActivityLevel.LIGHT, WeightGoal.MAINTAIN))
    }
}
