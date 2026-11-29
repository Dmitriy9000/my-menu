package app.mymenu.data

import app.mymenu.data.remote.MealPrompt
import app.mymenu.domain.Confidence
import app.mymenu.domain.Micronutrient
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPromptTest {

    companion object {
        /** A plausible model answer, in the schema's shape. */
        val SAMPLE = """
            {"is_food":true,"dish_name":"Гречка с курицей","notes":"Порция примерно на тарелке 26 см.",
             "items":[
              {"name":"Гречка отварная","grams":200,"confidence":"high",
               "per_100g":{"kcal":110,"protein":4.2,"fat":1.1,"carbs":21.3,"sugar":null,"fiber":2.7,"saturated_fat":0.2,"salt":0.3,
                 "micros":{${Micronutrient.entries.joinToString(",") { "\"${MealPrompt.microKey(it)}\":" + when (it) { Micronutrient.IRON -> "1.2"; Micronutrient.MAGNESIUM -> "51"; else -> "null" } }}}}},
              {"name":"Яйцо варёное","grams":150,"confidence":"medium","pieces":3,
               "alternatives":[{"name":"Яичница на масле","kcal":196,"protein":13.6,"fat":15,"carbs":0.8},
                               {"name":"Яйцо варёное","kcal":155,"protein":12.6,"fat":10.6,"carbs":1.1},
                               {"name":"","kcal":1,"protein":0,"fat":0,"carbs":0}],
               "per_100g":{"kcal":155,"protein":12.6,"fat":10.6,"carbs":1.1,"sugar":1.1,"fiber":null,"saturated_fat":3.3,"salt":0.3,"micros":{}}},
              {"name":"Куриная грудка","grams":120,"confidence":"low",
               "per_100g":{"kcal":165,"protein":31,"fat":3.6,"carbs":0,"sugar":null,"fiber":null,"saturated_fat":1,"salt":null,"micros":{}}},
              {"name":"","grams":50,"confidence":"medium","per_100g":{"kcal":1,"protein":0,"fat":0,"carbs":0,"micros":{}}},
              {"name":"Соус","grams":0,"confidence":"medium","per_100g":{"kcal":1,"protein":0,"fat":0,"carbs":0,"micros":{}}}
             ]}
        """.trimIndent()
    }

    @Test fun `parses items, skipping nameless and zero-gram ones`() {
        val a = MealPrompt.parse(SAMPLE)
        assertTrue(a.isFood)
        assertEquals("Гречка с курицей", a.dishName)
        assertEquals(listOf("Гречка отварная", "Яйцо варёное", "Куриная грудка"), a.items.map { it.name })

        val buckwheat = a.items[0]
        assertEquals(200.0, buckwheat.grams, 1e-9)
        assertEquals(Confidence.HIGH, buckwheat.confidence)
        assertEquals(110.0, buckwheat.per100g.kcal, 1e-9)
        assertNull(buckwheat.per100g.sugar)
        assertEquals(mapOf(Micronutrient.IRON to 1.2, Micronutrient.MAGNESIUM to 51.0), buckwheat.per100g.micros)
        assertEquals(Confidence.LOW, a.items[2].confidence)
        assertNull(buckwheat.pieces)
        assertEquals(emptyList<Any>(), buckwheat.alternatives)
    }

    @Test fun `alternatives and pieces`() {
        val eggs = MealPrompt.parse(SAMPLE).items[1]
        assertEquals(3.0, eggs.pieces!!, 1e-9)
        // The duplicate of the main reading and the nameless one are dropped.
        assertEquals(listOf("Яйцо варёное", "Яичница на масле"), eggs.options.map { it.first })
        val fried = eggs.options[1].second
        assertEquals(196.0, fried.kcal, 1e-9)
        assertEquals(15.0, fried.fat, 1e-9)
        assertEquals(0.3, fried.salt!!, 1e-9) // other nutrients come from the main reading
    }

    @Test fun `not food`() {
        val a = MealPrompt.parse("""{"is_food":false,"dish_name":"","items":[],"notes":"This is a cat."}""")
        assertFalse(a.isFood)
        assertEquals("This is a cat.", a.notes)
    }

    @Test fun `schema is valid for strict mode`() {
        // Strict structured outputs require every object to list all properties as required
        // and to disallow additional properties.
        fun check(node: JsonObject, path: String) {
            if (node["type"]?.let { it is JsonPrimitive && it.content == "object" } == true) {
                val props = node["properties"] as JsonObject
                val required = (node["required"] as JsonArray).map { it.jsonPrimitive.content }.toSet()
                assertEquals("required at $path", props.keys, required)
                assertEquals("additionalProperties at $path", "false", node["additionalProperties"]!!.jsonPrimitive.content)
                props.forEach { (k, v) -> check(v as JsonObject, "$path.$k") }
            }
            (node["items"] as? JsonObject)?.let { check(it, "$path[]") }
        }
        check(MealPrompt.schema, "$")
    }

    @Test fun `micro keys carry units`() {
        assertEquals("vitamin_c_mg", MealPrompt.microKey(Micronutrient.VITAMIN_C))
        assertEquals("vitamin_b12_mcg", MealPrompt.microKey(Micronutrient.VITAMIN_B12))
    }
}
