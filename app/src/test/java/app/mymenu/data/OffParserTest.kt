package app.mymenu.data

import app.mymenu.data.products.OffParser
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.ProductSource
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OffParserTest {
    private fun product(path: String) = Json.parseToJsonElement(Fixtures.text(path)).jsonObject["product"]!!.jsonObject

    @Test fun `parses macros, sizes and localized name`() {
        val p = OffParser.parse("4660202350066", product("off/found.json"), "{}", lang = "ru")!!
        assertEquals(ProductSource.OFF, p.source)
        assertEquals("Творожник с чёрной смородиной", p.name)
        assertEquals("Vkusvill", p.brand)
        assertEquals(140.0, p.servingG!!, 1e-9)
        assertEquals(240.5, p.per100g.kcal, 1e-9)
        assertEquals(8.2, p.per100g.protein, 1e-9)
        assertEquals(8.6, p.per100g.sugar!!, 1e-9)
    }

    @Test fun `converts micronutrients from grams`() {
        val p = OffParser.parse("3017624010701", product("off/with_micros.json"), "{}", lang = "en")!!
        assertEquals(43.0, p.per100g.micros[Micronutrient.SODIUM]!!, 1e-6) // 0.043 g
        assertEquals(10.6, p.per100g.saturatedFat!!, 1e-9)
    }

    @Test fun `no nutriments means no product`() {
        val json = Json.parseToJsonElement("""{"product_name":"X"}""").jsonObject
        assertNull(OffParser.parse("1", json, "{}", "en"))
    }
}
