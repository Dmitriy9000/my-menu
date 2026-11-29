package app.mymenu.data.remote

import app.mymenu.domain.Micronutrient
import app.mymenu.domain.Nutrients
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Building blocks for OpenAI strict JSON schemas, and parsing of the shared per-100 g nutrient object. */
internal object SchemaParts {

    /** Micronutrient keys carry their unit, e.g. `vitamin_c_mg`, `vitamin_b12_mcg`. */
    fun microKey(m: Micronutrient) = m.name.lowercase() + "_" + m.unit.name.lowercase()

    fun number() = buildJsonObject { put("type", "number") }
    fun string() = buildJsonObject { put("type", "string") }
    fun boolean() = buildJsonObject { put("type", "boolean") }
    fun nullable(type: String) = buildJsonObject { putJsonArray("type") { add(JsonPrimitive(type)); add(JsonPrimitive("null")) } }

    /** Strict mode: every property required, no additional properties. */
    fun strictObject(vararg props: Pair<String, JsonElement>) = buildJsonObject {
        put("type", "object")
        put("additionalProperties", false)
        putJsonObject("properties") { props.forEach { (k, v) -> put(k, v) } }
        put("required", buildJsonArray { props.forEach { add(JsonPrimitive(it.first)) } })
    }

    fun per100gSchema() = strictObject(
        "kcal" to number(),
        "protein" to number(),
        "fat" to number(),
        "carbs" to number(),
        "sugar" to nullable("number"),
        "fiber" to nullable("number"),
        "saturated_fat" to nullable("number"),
        "salt" to nullable("number"),
        "micros" to strictObject(*Micronutrient.entries.map { microKey(it) to nullable("number") }.toTypedArray()),
    )

    fun parsePer100g(n: JsonObject): Nutrients {
        val micros = n["micros"] as? JsonObject
        return Nutrients(
            kcal = n.num("kcal") ?: 0.0,
            protein = n.num("protein") ?: 0.0,
            fat = n.num("fat") ?: 0.0,
            carbs = n.num("carbs") ?: 0.0,
            sugar = n.num("sugar"),
            fiber = n.num("fiber"),
            saturatedFat = n.num("saturated_fat"),
            salt = n.num("salt"),
            micros = Micronutrient.entries.mapNotNull { m -> micros?.num(microKey(m))?.takeIf { it >= 0 }?.let { m to it } }.toMap(),
        )
    }

    fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    fun JsonObject.num(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.doubleOrNull
}
