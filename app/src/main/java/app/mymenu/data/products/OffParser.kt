package app.mymenu.data.products

import app.mymenu.domain.Micronutrient
import app.mymenu.domain.NutrientUnit
import app.mymenu.domain.Nutrients
import app.mymenu.domain.ProductSource
import app.mymenu.domain.convert
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Parses an Open Food Facts v2 `product` object. OFF stores `*_100g` values in grams (energy in kcal/kJ). */
object OffParser {

    private val MICRO_KEYS = listOf(
        "vitamin-a" to Micronutrient.VITAMIN_A,
        "vitamin-c" to Micronutrient.VITAMIN_C,
        "vitamin-d" to Micronutrient.VITAMIN_D,
        "vitamin-e" to Micronutrient.VITAMIN_E,
        "vitamin-k" to Micronutrient.VITAMIN_K,
        "vitamin-b1" to Micronutrient.THIAMIN,
        "vitamin-b2" to Micronutrient.RIBOFLAVIN,
        "vitamin-pp" to Micronutrient.NIACIN,
        "vitamin-b6" to Micronutrient.VITAMIN_B6,
        "vitamin-b9" to Micronutrient.FOLATE,
        "vitamin-b12" to Micronutrient.VITAMIN_B12,
        "calcium" to Micronutrient.CALCIUM,
        "iron" to Micronutrient.IRON,
        "magnesium" to Micronutrient.MAGNESIUM,
        "phosphorus" to Micronutrient.PHOSPHORUS,
        "potassium" to Micronutrient.POTASSIUM,
        "zinc" to Micronutrient.ZINC,
        "selenium" to Micronutrient.SELENIUM,
        "sodium" to Micronutrient.SODIUM,
        "cholesterol" to Micronutrient.CHOLESTEROL,
    )

    /** [lang] picks the localized name (`product_name_ru`, …) when present. Null if there's no usable nutrition. */
    fun parse(barcode: String, product: JsonObject, rawJson: String, lang: String): FetchedProduct? {
        val n = product["nutriments"] as? JsonObject ?: return null
        fun per100(key: String) = n.number("${key}_100g")

        val kcal = per100("energy-kcal") ?: per100("energy-kj")?.div(4.184) ?: return null
        val name = listOf("product_name_$lang", "product_name", "product_name_ru", "product_name_en")
            .firstNotNullOfOrNull { product.string(it)?.takeIf(String::isNotBlank) }
            ?: return null

        return FetchedProduct(
            barcode = barcode,
            name = VkusVillParser.decodeHtml(name),
            brand = product.string("brands")?.split(',')?.firstOrNull()?.trim()?.takeIf(String::isNotEmpty),
            source = ProductSource.OFF,
            packageG = product.number("product_quantity")?.takeIf { it > 0 },
            servingG = product.number("serving_quantity")?.takeIf { it > 0 },
            imageUrl = product.string("image_front_url"),
            per100g = Nutrients(
                kcal = kcal,
                protein = per100("proteins") ?: 0.0,
                fat = per100("fat") ?: 0.0,
                carbs = per100("carbohydrates") ?: 0.0,
                sugar = per100("sugars"),
                fiber = per100("fiber"),
                saturatedFat = per100("saturated-fat"),
                salt = per100("salt"),
                micros = MICRO_KEYS.mapNotNull { (key, micro) ->
                    per100(key)?.let { micro to NutrientUnit.G.convert(it, micro.unit) }
                }.toMap(),
            ),
            rawJson = rawJson,
        )
    }

    /** OFF sometimes sends numbers as strings. */
    private fun JsonObject.number(key: String): Double? =
        (this[key] as? JsonPrimitive)?.content?.toDoubleOrNull()
}
