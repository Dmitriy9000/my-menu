package app.mymenu.ui.manual

import app.mymenu.domain.Meal
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.Nutrients
import kotlin.math.abs

enum class Field { NAME, BRAND, KCAL, PROTEIN, FAT, CARBS, SUGAR, FIBER, SATURATED_FAT, SALT, PACKAGE_G, SERVING_G, GRAMS }

/** Text-field state for a manually entered product (values per 100 g) plus the amount eaten. */
data class ManualForm(
    val values: Map<Field, String> = emptyMap(),
    /** Not editable in the form; kept from a label read, an AI estimate, or the product being edited. */
    val micros: Map<Micronutrient, Double> = emptyMap(),
    val meal: Meal,
    val barcode: String? = null,
    val productId: Long = 0,
    val imageUrl: String? = null,
) {
    operator fun get(f: Field): String = values[f].orEmpty()

    fun with(f: Field, text: String) = copy(values = values + (f to text))

    private fun number(f: Field): Double? = get(f).trim().replace(',', '.').toDoubleOrNull()

    /** A non-blank field that isn't a valid non-negative number. */
    fun invalid(f: Field): Boolean = get(f).isNotBlank() && (number(f)?.let { it < 0 } ?: true)

    private val protein get() = number(Field.PROTEIN) ?: 0.0
    private val fat get() = number(Field.FAT) ?: 0.0
    private val carbs get() = number(Field.CARBS) ?: 0.0

    val kcalFromMacros: Double get() = protein * 4 + fat * 9 + carbs * 4

    /** Calories as entered, or computed from macros when left empty. */
    val kcal: Double get() = number(Field.KCAL) ?: kcalFromMacros

    /** Entered calories that disagree with the macros usually mean a typo (or per-serving values). */
    val kcalMismatch: Boolean get() {
        val entered = number(Field.KCAL) ?: return false
        if (kcalFromMacros <= 0) return false
        return abs(entered - kcalFromMacros) > maxOf(30.0, entered * 0.25)
    }

    /** More than 100 g of macros per 100 g is impossible; usually per-serving values were typed. */
    val macrosOver100: Boolean get() = protein + fat + carbs > 102

    val per100g: Nutrients get() = Nutrients(
        kcal = kcal,
        protein = protein,
        fat = fat,
        carbs = carbs,
        sugar = number(Field.SUGAR),
        fiber = number(Field.FIBER),
        saturatedFat = number(Field.SATURATED_FAT),
        salt = number(Field.SALT),
        micros = micros,
    )

    val packageG: Double? get() = number(Field.PACKAGE_G)?.takeIf { it > 0 }
    val servingG: Double? get() = number(Field.SERVING_G)?.takeIf { it > 0 }
    val grams: Double? get() = number(Field.GRAMS)?.takeIf { it > 0 && it < 10_000 }
    val amount: Nutrients? get() = grams?.let(per100g::forGrams)

    val valid: Boolean get() =
        get(Field.NAME).isNotBlank() &&
            grams != null &&
            Field.entries.none { it != Field.NAME && it != Field.BRAND && invalid(it) } &&
            !macrosOver100 &&
            kcal > 0
}
