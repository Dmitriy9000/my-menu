package app.mymenu.data

import app.mymenu.data.products.VkusVillParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Nutrition texts of ~300 real VkusVill products across categories (captured 2026-11-28). */
class VkusVillSamplesTest {

    @Test fun `every sample parses with kcal consistent with macros`() {
        val samples = Json.parseToJsonElement(Fixtures.text("vkusvill/nutrition_samples.json")).jsonObject
        val failures = samples.mapNotNull { (id, el) ->
            val o = el.jsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val text = o["nutrition"]!!.jsonPrimitive.content
            val n = VkusVillParser.parseNutrition(text) ?: return@mapNotNull "$id $name: not parsed\n    $text"
            val fromMacros = n.protein * 4 + n.fat * 9 + n.carbs * 4
            // Labels round and use different factors (fiber, polyols); flag only gross mismatches.
            if (n.kcal <= 0 && fromMacros > 5) return@mapNotNull "$id $name: kcal=0"
            if (abs(n.kcal - fromMacros) > maxOf(40.0, n.kcal * 0.3)) {
                "$id $name: kcal ${n.kcal} vs macros ${"%.1f".format(fromMacros)} (P${n.protein} F${n.fat} C${n.carbs})\n    $text"
            } else null
        }
        assertTrue("${failures.size}/${samples.size} failed:\n" + failures.joinToString("\n"), failures.isEmpty())
    }
}
