package app.mymenu.data.products

import app.mymenu.domain.ProductSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OffClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
) : ProductSourceClient {

    override val source = ProductSource.OFF

    internal var baseUrl = "https://world.openfoodfacts.org/"
    internal var language: () -> String = { "en" }

    override suspend fun byBarcode(code: String): FetchedProduct? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${baseUrl}api/v2/product/$code.json?fields=$FIELDS")
            // OFF asks API clients to identify themselves.
            .header("User-Agent", "MyMenu/0.1 (Android)")
            .build()
        http.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext null
            val body = response.body.string()
            if (!response.isSuccessful) throw IOException("Open Food Facts HTTP ${response.code}")
            val root = json.parseToJsonElement(body).jsonObject
            if (root["status"]?.jsonPrimitive?.intOrNull != 1) return@withContext null
            val product = root["product"] as? JsonObject ?: return@withContext null
            OffParser.parse(code, product, body, language())
        }
    }

    private companion object {
        val FIELDS = listOf(
            "code", "product_name", "product_name_ru", "product_name_en", "brands",
            "serving_quantity", "product_quantity", "image_front_url", "nutriments",
        ).joinToString(",")
    }
}
