package app.mymenu.domain

import kotlin.math.roundToInt

enum class ActivityLevel(val factor: Double) {
    SEDENTARY(1.2), LIGHT(1.375), MODERATE(1.55), ACTIVE(1.725)
}

enum class WeightGoal(val kcalFactor: Double) {
    LOSE(0.85), MAINTAIN(1.0), GAIN(1.10)
}

data class GoalSuggestion(
    val goals: Goals,
    val bmr: Double,
    val tdee: Double,
    /** True when BMR came from measured lean mass; false when estimated from weight/height/age. */
    val fromLeanMass: Boolean,
)

/**
 * Daily targets from body data.
 * - BMR: InBody/Cunningham-style 370 + 21.6 × FFM when body fat is known, otherwise Mifflin-St Jeor.
 * - Calories: BMR × activity × goal (−15 % to lose, +10 % to gain).
 * - Protein: 2.2 g per kg of lean mass (or 1.6 g per kg body weight without composition).
 * - Fat: 27 % of calories. Carbs: the rest.
 */
object GoalCalculator {
    fun suggest(
        latest: BodyMeasurement,
        profile: BodyProfile,
        currentYear: Int,
        activity: ActivityLevel,
        goal: WeightGoal,
    ): GoalSuggestion? {
        val weight = latest.weight.takeIf { it > 0 } ?: return null
        val ffm = latest.fatFreeMass
        val bmr = latest.bmr ?: run {
            val height = latest.heightCm ?: profile.heightCm ?: return null
            val age = profile.age(currentYear) ?: return null
            10 * weight + 6.25 * height - 5 * age + if (profile.male) 5 else -161
        }
        val tdee = bmr * activity.factor
        val kcal = tdee * goal.kcalFactor
        val protein = if (ffm != null) ffm * 2.2 else weight * 1.6
        val fat = kcal * 0.27 / 9
        val carbs = ((kcal - protein * 4 - fat * 9) / 4).coerceAtLeast(0.0)
        return GoalSuggestion(
            goals = Goals(
                kcal = (kcal / 10).roundToInt() * 10,
                proteinG = protein.roundToInt(),
                fatG = fat.roundToInt(),
                carbsG = carbs.roundToInt(),
            ),
            bmr = bmr,
            tdee = tdee,
            fromLeanMass = ffm != null,
        )
    }
}
