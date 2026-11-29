package app.mymenu.data

import app.mymenu.data.remote.OpenAiClient
import app.mymenu.data.remote.OpenAiException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OpenAiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: OpenAiClient

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        client = OpenAiClient(OkHttpClient(), Json { ignoreUnknownKeys = true }).apply {
            baseUrl = server.url("/v1/").toString()
        }
    }

    @After fun tearDown() = server.shutdown()

    @Test fun `lists only chat models, sorted, and sends the key`() = runTest {
        server.enqueue(MockResponse().setBody(
            """{"object":"list","data":[
                {"id":"gpt-5-mini","object":"model"},{"id":"whisper-1"},{"id":"gpt-4o-realtime-preview"},
                {"id":"o4-mini"},{"id":"text-embedding-3-small"},{"id":"gpt-5"}]}""",
        ))
        assertEquals(listOf("gpt-5", "gpt-5-mini", "o4-mini"), client.listModels("sk-test"))
        assertEquals("Bearer sk-test", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun `surfaces the API error message`() = runTest {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"Incorrect API key provided"}}"""))
        try {
            client.listModels("bad")
            fail("expected exception")
        } catch (e: OpenAiException) {
            assertEquals(401, e.httpCode)
            assertTrue(e.message!!.contains("Incorrect API key"))
        }
    }

    private fun completion(content: String?, refusal: String? = null, finish: String = "stop"): String {
        val msg = buildJsonObject {
            put("role", "assistant")
            put("content", content?.let(::JsonPrimitive) ?: JsonNull)
            put("refusal", refusal?.let(::JsonPrimitive) ?: JsonNull)
        }
        return buildJsonObject {
            put("id", "chatcmpl-1")
            putJsonArray("choices") { add(buildJsonObject { put("index", 0); put("message", msg); put("finish_reason", finish) }) }
            putJsonObject("usage") { put("prompt_tokens", 900); put("completion_tokens", 300) }
        }.toString()
    }

    @Test fun `meal analysis sends image and strict schema, parses the answer`() = runTest {
        server.enqueue(MockResponse().setBody(completion(MealPromptTest.SAMPLE)))
        val jpeg = byteArrayOf(-1, -40, -1, -32, 1, 2, 3)
        val a = client.analyzeMeal("sk-test", "gpt-5-mini", jpeg, "Russian", hint = "гречка с курицей")
        assertEquals(3, a.items.size)

        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        val body = Json.parseToJsonElement(req.body.readUtf8()).jsonObject
        assertEquals("gpt-5-mini", body["model"]!!.jsonPrimitive.content)
        val format = body["response_format"]!!.jsonObject
        assertEquals("json_schema", format["type"]!!.jsonPrimitive.content)
        assertEquals("true", format["json_schema"]!!.jsonObject["strict"]!!.jsonPrimitive.content)
        val userContent = body["messages"]!!.jsonArray[1].jsonObject["content"]!!.jsonArray
        assertTrue(userContent[0].jsonObject["text"]!!.jsonPrimitive.content.contains("гречка с курицей"))
        val url = userContent[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content
        assertEquals("data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(jpeg), url)
        assertTrue(body["messages"]!!.jsonArray[0].jsonObject["content"]!!.jsonPrimitive.content.contains("Russian"))
    }

    @Test fun `refusal and truncation are errors`() = runTest {
        server.enqueue(MockResponse().setBody(completion(null, refusal = "I can't help with that")))
        try { client.analyzeMeal("k", "m", byteArrayOf(1), "English", null); fail() } catch (e: OpenAiException) {
            assertTrue(e.message!!.contains("refused"))
        }
        server.enqueue(MockResponse().setBody(completion("{\"is_fo", finish = "length")))
        try { client.analyzeMeal("k", "m", byteArrayOf(1), "English", null); fail() } catch (e: OpenAiException) {
            assertTrue(e.message!!.contains("cut off"))
        }
    }
}
