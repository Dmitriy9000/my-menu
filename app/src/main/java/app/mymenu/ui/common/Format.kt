package app.mymenu.ui.common

import androidx.annotation.StringRes
import app.mymenu.R
import app.mymenu.domain.Meal
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.NutrientUnit
import app.mymenu.domain.ProductSource
import java.time.LocalTime
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Whole numbers from 10 up, one decimal below, two below 0.1 (e.g. 12 g protein, 0.4 g salt, 0.07 mg B2). */
fun fmt(value: Double): String = when {
    abs(value) >= 10 || value == value.roundToInt().toDouble() -> value.roundToInt().toString()
    abs(value) < 0.1 -> String.format(Locale.getDefault(), "%.2f", value)
    else -> String.format(Locale.getDefault(), "%.1f", value)
}

@StringRes
fun Meal.label(): Int = when (this) {
    Meal.BREAKFAST -> R.string.meal_breakfast
    Meal.LUNCH -> R.string.meal_lunch
    Meal.DINNER -> R.string.meal_dinner
    Meal.SNACK -> R.string.meal_snack
}

fun Meal.Companion.forTime(time: LocalTime = LocalTime.now()): Meal = when (time.hour) {
    in 4..10 -> Meal.BREAKFAST
    in 11..15 -> Meal.LUNCH
    in 16..21 -> Meal.DINNER
    else -> Meal.SNACK
}

@StringRes
fun ProductSource.label(): Int = when (this) {
    ProductSource.VKUSVILL -> R.string.source_vkusvill
    ProductSource.OFF -> R.string.source_off
    ProductSource.LLM -> R.string.source_llm
    ProductSource.MANUAL -> R.string.source_manual
}

@StringRes
fun NutrientUnit.label(): Int = when (this) {
    NutrientUnit.G -> R.string.unit_g
    NutrientUnit.MG -> R.string.unit_mg
    NutrientUnit.MCG -> R.string.unit_mcg
}

@StringRes
fun Micronutrient.label(): Int = when (this) {
    Micronutrient.VITAMIN_A -> R.string.micro_vitamin_a
    Micronutrient.VITAMIN_C -> R.string.micro_vitamin_c
    Micronutrient.VITAMIN_D -> R.string.micro_vitamin_d
    Micronutrient.VITAMIN_E -> R.string.micro_vitamin_e
    Micronutrient.VITAMIN_K -> R.string.micro_vitamin_k
    Micronutrient.THIAMIN -> R.string.micro_thiamin
    Micronutrient.RIBOFLAVIN -> R.string.micro_riboflavin
    Micronutrient.NIACIN -> R.string.micro_niacin
    Micronutrient.VITAMIN_B6 -> R.string.micro_vitamin_b6
    Micronutrient.FOLATE -> R.string.micro_folate
    Micronutrient.VITAMIN_B12 -> R.string.micro_vitamin_b12
    Micronutrient.CALCIUM -> R.string.micro_calcium
    Micronutrient.IRON -> R.string.micro_iron
    Micronutrient.MAGNESIUM -> R.string.micro_magnesium
    Micronutrient.PHOSPHORUS -> R.string.micro_phosphorus
    Micronutrient.POTASSIUM -> R.string.micro_potassium
    Micronutrient.ZINC -> R.string.micro_zinc
    Micronutrient.SELENIUM -> R.string.micro_selenium
    Micronutrient.SODIUM -> R.string.micro_sodium
    Micronutrient.CHOLESTEROL -> R.string.micro_cholesterol
}
