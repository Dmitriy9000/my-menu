package app.mymenu.data.remote

import app.mymenu.data.remote.SchemaParts.boolean
import app.mymenu.data.remote.SchemaParts.nullable
import app.mymenu.data.remote.SchemaParts.num
import app.mymenu.data.remote.SchemaParts.parsePer100g
import app.mymenu.data.remote.SchemaParts.per100gSchema
import app.mymenu.data.remote.SchemaParts.str
import app.mymenu.data.remote.SchemaParts.strictObject
import app.mymenu.data.remote.SchemaParts.string
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductFacts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Prompts and schema for reading a nutrition label, or estimating a food from its name. */
object ProductPrompt {

    fun labelPrompt(language: String) = """
        You read nutrition labels from photos of food packaging.
        - Extract the values exactly as printed, normalized to per 100 g (or per 100 ml for drinks).
        - If the label gives values per serving or per package only, convert to per 100 g using the stated weight.
        - If energy is only given in kJ, convert to kcal (1 kcal = 4.184 kJ). If both are given, use the kcal value.
        - Russian labels: "Пищевая ценность в 100 г: белки, жиры, углеводы", "энергетическая ценность (калорийность)".
        - Use null for anything not printed on the label. Do not guess values for this task.
        - Micronutrient fields carry their unit in the name (mg or mcg); convert % of daily value only if the
          reference amount is printed, otherwise null.
        - name and brand: as printed on the package if visible, otherwise an empty name and null brand.
          package_g: net weight if printed. serving_g: serving size if printed.
        - If no nutrition table is readable, set found to false.
        - Write notes (e.g. what was converted or unreadable) in $language.
    """.trimIndent()

    fun namePrompt(language: String) = """
        You estimate typical nutrition for a food described in words.
        - Give values per 100 g of the food as usually eaten (cooked if it's normally cooked), based on standard
          food composition data (USDA FoodData Central, Skurikhin tables).
        - serving_g: a typical single serving. package_g: null unless the description names a packaged product size.
        - Use null for values you can't reasonably estimate. Micronutrient fields carry their unit in the name.
        - name: a short clean name for the food in $language. brand: null unless a brand is named.
        - If the text doesn't describe a food, set found to false.
        - Write notes in $language.
    """.trimIndent()

    val schema: JsonObject by lazy {
        strictObject(
            "found" to boolean(),
            "name" to string(),
            "brand" to nullable("string"),
            "package_g" to nullable("number"),
            "serving_g" to nullable("number"),
            "per_100g" to per100gSchema(),
            "notes" to string(),
        )
    }

    fun parse(content: String, json: Json = Json): ProductFacts {
        val o = json.parseToJsonElement(content).jsonObject
        val per100 = (o["per_100g"] as? JsonObject)?.let(::parsePer100g) ?: Nutrients.ZERO
        return ProductFacts(
            found = o["found"]?.jsonPrimitive?.booleanOrNull ?: false,
            name = o.str("name").orEmpty().trim(),
            brand = o.str("brand")?.trim()?.takeIf(String::isNotEmpty),
            packageG = o.num("package_g")?.takeIf { it > 0 },
            servingG = o.num("serving_g")?.takeIf { it > 0 },
            per100g = per100,
            notes = o.str("notes").orEmpty(),
        )
    }
}
