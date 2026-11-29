package app.mymenu.domain

enum class Confidence { HIGH, MEDIUM, LOW }

/** Another plausible reading of an item (e.g. fried instead of boiled eggs), macros per 100 g. */
data class MealAlternative(
    val name: String,
    val kcal: Double,
    val protein: Double,
    val fat: Double,
    val carbs: Double,
)

/** One component recognized on a plate, with nutrients per 100 g as prepared. */
data class MealItem(
    val name: String,
    val grams: Double,
    val confidence: Confidence,
    val per100g: Nutrients,
    /** Countable units (3 eggs, 2 slices); [grams] is the total. */
    val pieces: Double? = null,
    val alternatives: List<MealAlternative> = emptyList(),
) {
    /** The main reading first, then the alternatives. Alternatives keep the main reading's other nutrients. */
    val options: List<Pair<String, Nutrients>> get() =
        listOf(name to per100g) + alternatives.map { a ->
            a.name to per100g.copy(kcal = a.kcal, protein = a.protein, fat = a.fat, carbs = a.carbs)
        }
}

data class MealAnalysis(
    val isFood: Boolean,
    val dishName: String,
    val items: List<MealItem>,
    val notes: String,
)
