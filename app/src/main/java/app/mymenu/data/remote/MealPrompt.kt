package app.mymenu.data.remote

import app.mymenu.domain.Confidence
import app.mymenu.domain.MealAnalysis
import app.mymenu.domain.MealAlternative
import app.mymenu.domain.MealItem
import app.mymenu.domain.Micronutrient
import app.mymenu.domain.Nutrients
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import app.mymenu.data.remote.SchemaParts.boolean
import app.mymenu.data.remote.SchemaParts.number
import app.mymenu.data.remote.SchemaParts.num
import app.mymenu.data.remote.SchemaParts.parsePer100g
import app.mymenu.data.remote.SchemaParts.per100gSchema
import app.mymenu.data.remote.SchemaParts.str
import app.mymenu.data.remote.SchemaParts.strictObject
import app.mymenu.data.remote.SchemaParts.string
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Prompt, JSON schema and response parsing for meal-photo recognition. */
object MealPrompt {
    internal fun microKey(m: Micronutrient) = SchemaParts.microKey(m)


    fun systemPrompt(language: String) = """
        You are a nutritionist estimating what a person is about to eat from a photo.
        - List each distinct food on the plate. Split a dish into components when they are visibly separate
          (e.g. rice, chicken breast, sauce, salad). Keep well-known mixed dishes as one item (borscht, plov, lasagna, olivier salad).
        - Estimate the edible weight in grams of what is visible. Use scale cues: a dinner plate is about 26 cm,
          a fork about 19 cm, a mug about 300 ml, plus packaging and hands.
        - Give nutrients per 100 g of the item as prepared (cooked, including typical oil or dressing), based on standard
          food composition data (USDA FoodData Central, Skurikhin tables). Use null for values you can't reasonably estimate.
        - Micronutrient fields carry their unit in the name (mg or mcg) and are per 100 g.
        - When the photo leaves the preparation or exact kind open (eggs: boiled / fried in oil / raw; chicken: grilled
          breast / fried thigh; a white drink: milk / kefir), put the most likely reading in name and per_100g and list up
          to 3 other plausible readings in alternatives, each with macros per 100 g. Alternatives must differ meaningfully
          in preparation or kind and in nutrition; never list synonyms or minor variations of the main reading.
          Whole uncooked foods (eggs in the shell, raw meat or fish, dry grains or pasta) are usually about to be cooked:
          offer the common preparations (eggs: boiled, fried in oil, scrambled, raw). Leave alternatives empty when it's clear.
        - Alternatives describe the same food only. Never fold a separate food into an alternative: fried eggs next to
          meat are two items (eggs, meat), each with its own alternatives.
        - pieces: the number of countable units when the food comes that way (eggs, slices, cookies, dumplings), else null.
          grams is the total for all pieces.
        - Confidence: high when the food and portion are clear, low when the food is ambiguous or mostly hidden.
        - Write names, dish_name and notes in $language. Keep names short and specific ("Гречка отварная", "Grilled chicken breast").
        - If the image shows no food, set is_food to false and return an empty items list.
        - The user may add a hint. It is authoritative and overrides what you see: rename items, change amounts,
          add items, and leave out anything the user says they didn't eat or that isn't there.
    """.trimIndent()

    fun userText(hint: String?) =
        if (hint.isNullOrBlank()) "Estimate this meal." else "Estimate this meal. User's hint: $hint"

    /** OpenAI structured-output schema (strict mode: every property required, nullable via type unions). */
    val schema: JsonObject by lazy {
        val item = strictObject(
            "name" to buildJsonObject { put("type", "string") },
            "grams" to number(),
            "confidence" to buildJsonObject {
                put("type", "string")
                putJsonArray("enum") { Confidence.entries.forEach { add(JsonPrimitive(it.name.lowercase())) } }
            },
            "per_100g" to per100gSchema(),
            "pieces" to SchemaParts.nullable("number"),
            "alternatives" to buildJsonObject {
                put("type", "array")
                put(
                    "items",
                    strictObject("name" to SchemaParts.string(), "kcal" to number(), "protein" to number(), "fat" to number(), "carbs" to number()),
                )
            },
        )
        strictObject(
            "is_food" to buildJsonObject { put("type", "boolean") },
            "dish_name" to buildJsonObject { put("type", "string") },
            "items" to buildJsonObject { put("type", "array"); put("items", item) },
            "notes" to buildJsonObject { put("type", "string") },
        )
    }

    fun parse(content: String, json: Json = Json): MealAnalysis {
        val o = json.parseToJsonElement(content).jsonObject
        val items = (o["items"] as? JsonArray).orEmpty().mapNotNull { el ->
            val it = el as? JsonObject ?: return@mapNotNull null
            val name = it.str("name")?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            val grams = it.num("grams")?.takeIf { g -> g > 0 } ?: return@mapNotNull null
            val n = it["per_100g"] as? JsonObject ?: return@mapNotNull null
            MealItem(
                name = name,
                grams = grams,
                confidence = Confidence.entries.find { c -> c.name.equals(it.str("confidence"), ignoreCase = true) } ?: Confidence.MEDIUM,
                per100g = parsePer100g(n),
                pieces = it.num("pieces")?.takeIf { p -> p > 0 },
                alternatives = (it["alternatives"] as? JsonArray).orEmpty().mapNotNull { a ->
                    val o = a as? JsonObject ?: return@mapNotNull null
                    val altName = o.str("name")?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                    MealAlternative(altName, o.num("kcal") ?: 0.0, o.num("protein") ?: 0.0, o.num("fat") ?: 0.0, o.num("carbs") ?: 0.0)
                }.filter { alt -> !alt.name.equals(name, ignoreCase = true) }.take(3),
            )
        }
        return MealAnalysis(
            isFood = o["is_food"]?.jsonPrimitive?.booleanOrNull ?: items.isNotEmpty(),
            dishName = o.str("dish_name").orEmpty(),
            items = items,
            notes = o.str("notes").orEmpty(),
        )
    }
}
