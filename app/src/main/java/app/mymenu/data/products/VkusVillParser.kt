package app.mymenu.data.products

import app.mymenu.domain.Micronutrient
import app.mymenu.domain.NutrientUnit
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource
import app.mymenu.domain.convert
import app.mymenu.domain.total
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses VkusVill product JSON. Nutrition is free Russian text, optionally one segment per
 * supplier separated by `<br>`, e.g.
 * `ООО "ПОЛЯНА": белки 8.1 г, жиры 5.2 г, углеводы 27.5 г, в том числе сахара (общие) - 1.7 г, соль - 0.9 г; 189.2 ккал`.
 * Micronutrients come as separate properties such as `Кальций` → `120 мг`.
 */
object VkusVillParser {

    /** Returns null when the product has no parseable nutrition, so the next source can be tried. */
    fun parseProduct(barcode: String, data: JsonObject, rawJson: String): FetchedProduct? {
        val props = data["properties"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val name = o.string("name") ?: return@mapNotNull null
            name to (o.string("value") ?: "")
        }
        val nutritionText = props.firstOrNull { it.first.contains("ценност", ignoreCase = true) }?.second
            ?: return null
        val macros = parseNutrition(nutritionText) ?: return null
        val micros = props.mapNotNull { (n, v) -> parseMicro(n, v) }.toMap()

        val name = decodeHtml(data.string("name") ?: return null)
        val packageG = data["weight"]?.let { it as? JsonObject }?.let(::weightToGrams)
        return FetchedProduct(
            barcode = barcode,
            name = name,
            brand = data.string("brand")?.let(::decodeHtml) ?: "ВкусВилл",
            source = ProductSource.VKUSVILL,
            packageG = packageG,
            servingG = pieceGrams(name, packageG),
            imageUrl = data["images"]?.jsonArray?.firstOrNull()?.jsonObject?.string("medium"),
            per100g = macros.copy(micros = micros),
            rawJson = rawJson,
        )
    }

    private const val NUM = """(\d+(?:[.,]\d+)?)"""
    private const val SEP = """\s*[-–:]?\s*"""
    private val PROTEIN = Regex("""белк\p{L}*$SEP$NUM""")
    private val FAT = Regex("""(насыщенн\p{L}*\s+)?жир\p{L}*$SEP$NUM""")
    private val CARBS = Regex("""углевод\p{L}*$SEP$NUM""")
    private val SUGAR = Regex("""(добавленн\p{L}*\s+)?сахар\p{L}*(?:\s*\(общие\))?$SEP$NUM""")
    private val FIBER = Regex("""(?:пищев\p{L}*\s+волокн\p{L}*|клетчатк\p{L}*)$SEP$NUM""")
    private val SALT = Regex("""соль$SEP$NUM""")
    private val KCAL = Regex("""$NUM\s*ккал""")

    /** Parses all supplier segments and averages them (the label in hand matches one of them). */
    internal fun parseNutrition(text: String): Nutrients? {
        val segments = text.split(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE))
            .mapNotNull { parseSegment(stripSuppliers(it.lowercase())) }
        if (segments.isEmpty()) return null
        return segments.total().scaled(1.0 / segments.size)
    }

    private val NUTRIENT_WORD = Regex("""белк|жир|углевод|ккал""")

    /**
     * Removes supplier names, which appear either as a prefix (`ООО "X": белки …`) or as a
     * trailing list (`… 157 ккал Поставщики: ООО "X"; …`).
     */
    internal fun stripSuppliers(segment: String): String {
        val body = segment.substringBefore("поставщики")
        val colon = body.indexOf(':')
        return if (colon >= 0 && !NUTRIENT_WORD.containsMatchIn(body.substring(0, colon))) body.substring(colon + 1) else body
    }

    private fun parseSegment(s: String): Nutrients? {
        val protein = PROTEIN.number(s)
        val fat = FAT.findAll(s).firstOrNull { it.groupValues[1].isEmpty() }?.number()
        val saturated = FAT.findAll(s).firstOrNull { it.groupValues[1].isNotEmpty() }?.number()
        val carbs = CARBS.number(s)
        val sugar = SUGAR.findAll(s).firstOrNull { it.groupValues[1].isEmpty() }?.number()
        val kcal = KCAL.number(s)
        if (kcal == null && protein == null && fat == null && carbs == null) return null
        val p = protein ?: 0.0
        val f = fat ?: 0.0
        val c = carbs ?: 0.0
        return Nutrients(
            kcal = kcal ?: (p * 4 + f * 9 + c * 4),
            protein = p,
            fat = f,
            carbs = c,
            sugar = sugar,
            fiber = FIBER.number(s),
            saturatedFat = saturated,
            salt = SALT.number(s),
        )
    }

    private val MICRO_NUMBER = Regex(NUM)
    private val MICRO_UNIT = Regex("""(?<![\p{L}])(мкг|мг|г)(?![\p{L}])""")
    private val NAME_UNIT_SUFFIX = Regex(""",\s*(мкг|мг|г)\s*$""")
    private val PARENTHESES = Regex("""\([^)]*\)""")
    private val VITAMIN = Regex("""^витамин\s*([a-z]{1,2}\d{0,2})$""")
    private val NAMED = mapOf(
        "кальций" to Micronutrient.CALCIUM,
        "фосфор" to Micronutrient.PHOSPHORUS,
        "железо" to Micronutrient.IRON,
        "магний" to Micronutrient.MAGNESIUM,
        "калий" to Micronutrient.POTASSIUM,
        "цинк" to Micronutrient.ZINC,
        "селен" to Micronutrient.SELENIUM,
        "натрий" to Micronutrient.SODIUM,
        "холестерин" to Micronutrient.CHOLESTEROL,
        "фолиевая кислота" to Micronutrient.FOLATE,
        "ниацин" to Micronutrient.NIACIN,
        "тиамин" to Micronutrient.THIAMIN,
        "рибофлавин" to Micronutrient.RIBOFLAVIN,
    )
    private val VITAMIN_CODES = mapOf(
        "a" to Micronutrient.VITAMIN_A,
        "c" to Micronutrient.VITAMIN_C,
        "d" to Micronutrient.VITAMIN_D,
        "d3" to Micronutrient.VITAMIN_D,
        "e" to Micronutrient.VITAMIN_E,
        "k" to Micronutrient.VITAMIN_K,
        "k1" to Micronutrient.VITAMIN_K,
        "b1" to Micronutrient.THIAMIN,
        "b2" to Micronutrient.RIBOFLAVIN,
        "b3" to Micronutrient.NIACIN,
        "pp" to Micronutrient.NIACIN,
        "b6" to Micronutrient.VITAMIN_B6,
        "b9" to Micronutrient.FOLATE,
        "b12" to Micronutrient.VITAMIN_B12,
    )

    /** Cyrillic letters that look like the Latin vitamin letters (В12 is often typed in Cyrillic). */
    private val LOOKALIKES = mapOf('а' to 'a', 'в' to 'b', 'с' to 'c', 'д' to 'd', 'е' to 'e', 'к' to 'k', 'р' to 'p')

    internal fun parseMicro(name: String, value: String): Pair<Micronutrient, Double>? {
        val lowerName = name.trim().lowercase()
        val nameUnit = NAME_UNIT_SUFFIX.find(lowerName)?.groupValues?.get(1)
        val key = lowerName.replace(NAME_UNIT_SUFFIX, "").replace(PARENTHESES, "").trim()
        val micro = NAMED[key] ?: run {
            if (!key.startsWith("витамин")) return null
            val code = key.removePrefix("витамин").trim().map { LOOKALIKES[it] ?: it }.joinToString("")
            VITAMIN.find("витамин $code")?.groupValues?.get(1)?.let(VITAMIN_CODES::get)
        } ?: return null
        val lowerValue = value.lowercase()
        val amount = MICRO_NUMBER.find(lowerValue)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: return null
        // No recognizable mass unit (e.g. "400 МЕ") means we can't convert it safely.
        val unitText = MICRO_UNIT.find(lowerValue)?.groupValues?.get(1) ?: nameUnit ?: return null
        val unit = when (unitText) {
            "мкг" -> NutrientUnit.MCG
            "мг" -> NutrientUnit.MG
            else -> NutrientUnit.G
        }
        return micro to unit.convert(amount, micro.unit)
    }

    private val PIECES = Regex("""(\d+)\s*шт""")

    /** For multi-piece packs ("…, 10 шт" weighing 750 g) a serving is one piece. */
    internal fun pieceGrams(name: String, packageG: Double?): Double? {
        val count = PIECES.find(name)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 1 } ?: return null
        return packageG?.div(count)
    }

    private fun weightToGrams(w: JsonObject): Double? {
        val value = w["value"]?.jsonPrimitive?.doubleOrNull ?: return null
        return when (w.string("unit")?.lowercase()) {
            "кг", "л" -> value * 1000
            "г", "мл" -> value
            else -> null
        }
    }

    private val ENTITIES = mapOf(
        "nbsp" to " ", "quot" to "\"", "amp" to "&", "lt" to "<", "gt" to ">",
        "laquo" to "«", "raquo" to "»", "apos" to "'", "ndash" to "–", "mdash" to "—",
    )

    internal fun decodeHtml(s: String): String =
        Regex("""&(#\d+|[a-z]+);""").replace(s) { m ->
            val e = m.groupValues[1]
            if (e.startsWith("#")) e.drop(1).toIntOrNull()?.toChar()?.toString() ?: m.value
            else ENTITIES[e] ?: m.value
        }.replace(Regex("""\s+"""), " ").trim()

    private fun Regex.number(s: String): Double? = find(s)?.number()
    private fun MatchResult.number(): Double? = groupValues.last().replace(',', '.').toDoubleOrNull()
}

internal fun JsonObject.string(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
