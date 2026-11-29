package app.mymenu.data.products

import app.mymenu.domain.ProductSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Minimal MCP client for VkusVill's public catalog (streamable HTTP, JSON-RPC). The server is
 * stateless and catalog tools work without OAuth, so each lookup is a single `tools/call`.
 */
@Singleton
class VkusVillClient @Inject constructor(
    private val http: OkHttpClient,
    private val json: Json,
) : ProductSourceClient {

    override val source = ProductSource.VKUSVILL

    internal var endpoint = "https://mcp.vkusvill.ru/mcp"
    private val ids = AtomicInteger()

    /** The barcode tool only accepts EAN-13. */
    override fun supports(code: String) = code.length == 13

    override suspend fun byBarcode(code: String): FetchedProduct? {
        val text = callTool("vkusvill_product_barcode", buildJsonObject { put("barcode", code) })
        val payload = json.parseToJsonElement(text).jsonObject
        if (payload["ok"]?.jsonPrimitive?.booleanOrNull != true) {
            val error = payload["error"] as? JsonObject
            val status = error?.get("http_status")?.jsonPrimitive?.intOrNull
            // Not found is reported as invalid_input with HTTP 400 or 404.
            if (error?.string("code") == "invalid_input" || status == 404) return null
            throw IOException("VkusVill: ${error?.string("message") ?: "unknown error"}")
        }
        val data = payload["data"] as? JsonObject ?: return null
        return VkusVillParser.parseProduct(code, data, text).also {
            // VkusVill has the product but we couldn't read its nutrition: worth knowing about.
            if (it == null) android.util.Log.w("ProductLookup", "$code: VkusVill product without parseable nutrition: ${data.string("name")}")
        }
    }

    /** Returns the text content of the tool result (VkusVill puts a JSON document there). */
    private suspend fun callTool(name: String, arguments: JsonObject): String = withContext(Dispatchers.IO) {
        val rpc = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", ids.incrementAndGet())
            put("method", "tools/call")
            putJsonObject("params") {
                put("name", name)
                put("arguments", arguments)
            }
        }
        val request = Request.Builder()
            .url(endpoint)
            .header("Accept", "application/json, text/event-stream")
            .header("MCP-Protocol-Version", PROTOCOL_VERSION)
            .post(rpc.toString().toRequestBody("application/json".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) throw IOException("VkusVill HTTP ${response.code}")
            val message = json.parseToJsonElement(jsonRpcPayload(body, response.header("Content-Type"))).jsonObject
            (message["error"] as? JsonObject)?.let { throw IOException("VkusVill: ${it.string("message")}") }
            val result = message["result"]?.jsonObject ?: throw IOException("VkusVill: empty result")
            result["content"]?.jsonArray
                ?.map { it.jsonObject }
                ?.firstOrNull { it.string("type") == "text" }
                ?.string("text")
                ?: throw IOException("VkusVill: no text content")
        }
    }

    companion object {
        private const val PROTOCOL_VERSION = "2025-03-26"

        /** Streamable HTTP may answer with SSE; the JSON-RPC message is then in the `data:` lines. */
        internal fun jsonRpcPayload(body: String, contentType: String?): String {
            if (contentType?.startsWith("text/event-stream") != true) return body
            return body.split(Regex("\r?\n\r?\n"))
                .map { event -> event.lines().filter { it.startsWith("data:") }.joinToString("\n") { it.removePrefix("data:").trim() } }
                .lastOrNull { it.isNotBlank() }
                ?: throw IOException("VkusVill: empty event stream")
        }
    }
}
