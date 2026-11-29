package app.mymenu.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import android.util.Log
import app.mymenu.domain.MealAnalysis
import app.mymenu.domain.ProductFacts
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

class OpenAiException(val httpCode: Int, message: String) : Exception(message)

@Singleton
class OpenAiClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
) {
    /** Overridable for tests. */
    internal var baseUrl: String = "https://api.openai.com/v1/"

    /** Lists chat-capable models; doubles as an API-key check. */
    suspend fun listModels(apiKey: String): List<String> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(baseUrl + "models")
            .header("Authorization", "Bearer $apiKey")
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) throw OpenAiException(response.code, errorMessage(body, response.code))
            json.decodeFromString<ModelList>(body).data.map { it.id }.filter(::isChatModel).sorted()
        }
    }

    /**
     * Sends a meal photo (JPEG) to a vision model with a strict JSON schema.
     * [language] is the language for names and notes, e.g. "Russian".
     */
    suspend fun analyzeMeal(apiKey: String, model: String, jpeg: ByteArray, language: String, hint: String?): MealAnalysis =
        MealPrompt.parse(
            structured(apiKey, model, MealPrompt.systemPrompt(language), MealPrompt.userText(hint), jpeg, "meal_estimate", MealPrompt.schema),
            json,
        )

    /** Reads the nutrition table from a photo of a package; values are normalized to per 100 g. */
    suspend fun readLabel(apiKey: String, model: String, jpeg: ByteArray, language: String): ProductFacts =
        ProductPrompt.parse(
            structured(apiKey, model, ProductPrompt.labelPrompt(language), "Read this label.", jpeg, "label", ProductPrompt.schema),
            json,
        )

    /** Typical nutrition per 100 g for a food described in words. */
    suspend fun estimateByName(apiKey: String, model: String, description: String, language: String): ProductFacts =
        ProductPrompt.parse(
            structured(apiKey, model, ProductPrompt.namePrompt(language), "Food: $description", null, "food_estimate", ProductPrompt.schema),
            json,
        )

    /** Chat Completions call with a strict JSON-schema response; returns the JSON content string. */
    private suspend fun structured(
        apiKey: String,
        model: String,
        system: String,
        userText: String,
        jpeg: ByteArray?,
        schemaName: String,
        schema: JsonObject,
    ): String = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", system)
                })
                add(buildJsonObject {
                    put("role", "user")
                    putJsonArray("content") {
                        add(buildJsonObject { put("type", "text"); put("text", userText) })
                        if (jpeg != null) add(buildJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:image/jpeg;base64," + encodeBase64(jpeg))
                                put("detail", "high")
                            }
                        })
                    }
                })
            }
            putJsonObject("response_format") {
                put("type", "json_schema")
                putJsonObject("json_schema") {
                    put("name", schemaName)
                    put("strict", true)
                    put("schema", schema)
                }
            }
        }
        val request = Request.Builder()
            .url(baseUrl + "chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) throw OpenAiException(response.code, errorMessage(text, response.code))
            val root = json.parseToJsonElement(text).jsonObject
            (root["usage"] as? JsonObject)?.let { Log.d(TAG, "$schemaName usage ($model): $it") }
            val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?: throw OpenAiException(response.code, "empty response")
            val message = choice["message"]?.jsonObject
            message?.string("refusal")?.let { throw OpenAiException(response.code, "model refused: $it") }
            if (choice.string("finish_reason") == "length") throw OpenAiException(response.code, "response was cut off")
            message?.string("content") ?: throw OpenAiException(response.code, "no content")
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

    private fun errorMessage(body: String, code: Int): String =
        runCatching { json.decodeFromString<ErrorEnvelope>(body).error.message }.getOrNull()
            ?: "HTTP $code"

    @Serializable private data class ModelList(val data: List<Model>)
    @Serializable private data class Model(val id: String)
    @Serializable private data class ErrorEnvelope(val error: ErrorBody)
    @Serializable private data class ErrorBody(val message: String)

    companion object {
        private const val TAG = "OpenAi"

        /** android.util.Base64 isn't available in JVM unit tests. */
        private fun encodeBase64(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)

        private val NON_CHAT = listOf("audio", "realtime", "tts", "transcribe", "image", "search", "embedding", "moderation")

        internal fun isChatModel(id: String): Boolean =
            (id.startsWith("gpt-") || id.matches(Regex("^o\\d.*"))) && NON_CHAT.none { it in id }
    }
}
