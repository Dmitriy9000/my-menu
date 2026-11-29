package app.mymenu.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class FoodSearchTest {
    private fun s(name: String, lastUsed: Long, brand: String? = null) =
        FoodSuggestion(name, brand, Nutrients(kcal = 100.0), null, lastUsed, null)

    private val all = listOf(
        s("Яйцо куриное высшей категории СВ, 10 шт", 10),
        s("Яичница из двух яиц", 30),
        s("Гречка отварная", 20),
        s("Молоко «Простоквашино» 2,5%", 5, brand = "Простоквашино"),
        s("Куриная грудка", 40),
        s("Суп куриный", 1),
        s("Ёжики мясные", 2),
    )

    @Test fun `prefix of the name beats a word start, which beats a substring`() {
        // "кур": "Куриная грудка" (name start) > "Суп куриный" (word start) > "Яйцо куриное…"? also word start,
        // so among equal scores the most recent wins.
        assertEquals(listOf("Куриная грудка", "Яйцо куриное высшей категории СВ, 10 шт", "Суп куриный"),
            FoodSearch.rank("кур", all).map { it.name })
    }

    @Test fun `all words must match, in any order and case`() {
        assertEquals(listOf("Яйцо куриное высшей категории СВ, 10 шт"), FoodSearch.rank("КУРИНОЕ яйцо", all).map { it.name })
    }

    @Test fun `brand is searchable and yo equals ye`() {
        assertEquals("Молоко «Простоквашино» 2,5%", FoodSearch.rank("простоквашино", all).first().name)
        assertEquals("Ёжики мясные", FoodSearch.rank("ежики", all).first().name)
    }

    @Test fun `empty query lists the most recent`() {
        assertEquals(listOf("Куриная грудка", "Яичница из двух яиц", "Гречка отварная"), FoodSearch.rank("  ", all, limit = 3).map { it.name })
    }

    @Test fun `no match`() {
        assertEquals(emptyList<FoodSuggestion>(), FoodSearch.rank("пицца", all))
    }
}
