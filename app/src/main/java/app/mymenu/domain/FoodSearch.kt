package app.mymenu.domain

/** Something eaten before that can be logged again: a saved product, or a past entry without one (AI or quick entries). */
data class FoodSuggestion(
    val name: String,
    val brand: String?,
    val per100g: Nutrients,
    val productId: Long?,
    /** When it was last logged (or saved, for a product never logged). */
    val lastUsed: Long,
    /** The amount eaten last time, as a default. */
    val lastGrams: Double?,
)

object FoodSearch {
    /**
     * Ranks [candidates] for [query]: every query word must appear in the name or brand; matches at
     * the start of the name rank above matches at the start of a word, which rank above matches
     * inside a word. Ties go to the most recently used. An empty query lists the most recent.
     */
    fun rank(query: String, candidates: List<FoodSuggestion>, limit: Int = 6): List<FoodSuggestion> {
        val words = normalize(query).split(' ').filter(String::isNotEmpty)
        if (words.isEmpty()) return candidates.sortedByDescending { it.lastUsed }.take(limit)
        return candidates.mapNotNull { c ->
            val name = normalize(c.name)
            val text = name + " " + normalize(c.brand.orEmpty())
            if (words.any { it !in text }) return@mapNotNull null
            val score = words.sumOf { w ->
                when {
                    name.startsWith(w) -> 3
                    Regex("(^|[^\\p{L}\\p{N}])" + Regex.escape(w)).containsMatchIn(text) -> 2
                    else -> 1
                }.toInt()
            }
            c to score
        }
            .sortedWith(compareByDescending<Pair<FoodSuggestion, Int>> { it.second }.thenByDescending { it.first.lastUsed })
            .map { it.first }
            .take(limit)
    }

    /** Case-insensitive, ё = е, punctuation and repeated spaces collapsed. */
    internal fun normalize(s: String): String =
        s.lowercase().replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}%]+"), " ").trim()
}
