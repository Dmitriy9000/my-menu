package app.mymenu.domain

enum class NutrientUnit { G, MG, MCG }

/**
 * Micronutrients with FDA adult Daily Values as default targets.
 * [isLimit] marks nutrients where the target is an upper bound rather than a minimum.
 */
enum class Micronutrient(val unit: NutrientUnit, val dailyValue: Double, val isLimit: Boolean = false) {
    VITAMIN_A(NutrientUnit.MCG, 900.0),
    VITAMIN_C(NutrientUnit.MG, 90.0),
    VITAMIN_D(NutrientUnit.MCG, 20.0),
    VITAMIN_E(NutrientUnit.MG, 15.0),
    VITAMIN_K(NutrientUnit.MCG, 120.0),
    THIAMIN(NutrientUnit.MG, 1.2),
    RIBOFLAVIN(NutrientUnit.MG, 1.3),
    NIACIN(NutrientUnit.MG, 16.0),
    VITAMIN_B6(NutrientUnit.MG, 1.7),
    FOLATE(NutrientUnit.MCG, 400.0),
    VITAMIN_B12(NutrientUnit.MCG, 2.4),
    CALCIUM(NutrientUnit.MG, 1300.0),
    IRON(NutrientUnit.MG, 18.0),
    MAGNESIUM(NutrientUnit.MG, 420.0),
    PHOSPHORUS(NutrientUnit.MG, 1250.0),
    POTASSIUM(NutrientUnit.MG, 4700.0),
    ZINC(NutrientUnit.MG, 11.0),
    SELENIUM(NutrientUnit.MCG, 55.0),
    SODIUM(NutrientUnit.MG, 2300.0, isLimit = true),
    CHOLESTEROL(NutrientUnit.MG, 300.0, isLimit = true),
}

/**
 * A nutrient amount: either per 100 g (on a product) or absolute (on a log entry).
 * Macros are always present; the optional fields are null when the source didn't report them,
 * which is different from a reported zero.
 */
data class Nutrients(
    val kcal: Double = 0.0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
    val sugar: Double? = null,
    val fiber: Double? = null,
    val saturatedFat: Double? = null,
    val salt: Double? = null,
    val micros: Map<Micronutrient, Double> = emptyMap(),
) {
    fun scaled(factor: Double) = Nutrients(
        kcal = kcal * factor,
        protein = protein * factor,
        fat = fat * factor,
        carbs = carbs * factor,
        sugar = sugar?.times(factor),
        fiber = fiber?.times(factor),
        saturatedFat = saturatedFat?.times(factor),
        salt = salt?.times(factor),
        micros = micros.mapValues { it.value * factor },
    )

    /** Treats this value as per-100 g and returns the amount in [grams]. */
    fun forGrams(grams: Double) = scaled(grams / 100.0)

    operator fun plus(other: Nutrients) = Nutrients(
        kcal = kcal + other.kcal,
        protein = protein + other.protein,
        fat = fat + other.fat,
        carbs = carbs + other.carbs,
        sugar = sumOrNull(sugar, other.sugar),
        fiber = sumOrNull(fiber, other.fiber),
        saturatedFat = sumOrNull(saturatedFat, other.saturatedFat),
        salt = sumOrNull(salt, other.salt),
        micros = (micros.keys + other.micros.keys)
            .associateWith { (micros[it] ?: 0.0) + (other.micros[it] ?: 0.0) },
    )

    companion object {
        val ZERO = Nutrients()
    }
}

fun Iterable<Nutrients>.total(): Nutrients = fold(Nutrients.ZERO, Nutrients::plus)

private fun sumOrNull(a: Double?, b: Double?): Double? =
    if (a == null && b == null) null else (a ?: 0.0) + (b ?: 0.0)

fun NutrientUnit.convert(value: Double, to: NutrientUnit): Double = value * factor / to.factor

private val NutrientUnit.factor: Double
    get() = when (this) {
        NutrientUnit.G -> 1.0
        NutrientUnit.MG -> 1e-3
        NutrientUnit.MCG -> 1e-6
    }
