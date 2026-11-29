package app.mymenu.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Real API responses captured on 2026-11-28, stored under src/test/resources. */
object Fixtures {
    fun text(path: String): String =
        requireNotNull(Fixtures::class.java.getResource("/$path")) { "missing fixture $path" }.readText()

    /** The JSON document inside a VkusVill MCP tools/call response. */
    fun vkusVillPayload(path: String): Pair<String, JsonObject> {
        val rpc = Json.parseToJsonElement(text(path)).jsonObject
        val inner = rpc["result"]!!.jsonObject["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content
        return inner to Json.parseToJsonElement(inner).jsonObject
    }
}
