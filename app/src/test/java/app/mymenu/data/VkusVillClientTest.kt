package app.mymenu.data

import app.mymenu.data.products.VkusVillClient
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VkusVillClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: VkusVillClient

    @Before fun setUp() {
        server = MockWebServer().apply { start() }
        client = VkusVillClient(OkHttpClient(), Json { ignoreUnknownKeys = true }).apply {
            endpoint = server.url("/mcp").toString()
        }
    }

    @After fun tearDown() = server.shutdown()

    @Test fun `found product, sends a tools call with protocol header`() = runTest {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(Fixtures.text("vkusvill/single.json")))
        val p = client.byBarcode("4660202350066")!!
        assertEquals(240.5, p.per100g.kcal, 1e-9)

        val req = server.takeRequest()
        assertEquals("2025-03-26", req.getHeader("MCP-Protocol-Version"))
        val body = req.body.readUtf8()
        assertTrue(body, body.contains("\"tools/call\"") && body.contains("vkusvill_product_barcode") && body.contains("4660202350066"))
    }

    @Test fun `not found returns null`() = runTest {
        server.enqueue(MockResponse().setBody(Fixtures.text("vkusvill/not_found.json")))
        assertNull(client.byBarcode("2100100480219"))
    }

    @Test fun `SSE responses are unwrapped`() = runTest {
        val json = Fixtures.text("vkusvill/single.json").replace("\n", "")
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("event: message\ndata: $json\n\n"))
        assertEquals(240.5, client.byBarcode("4660202350066")!!.per100g.kcal, 1e-9)
    }

    @Test fun `only EAN-13 is supported`() {
        assertTrue(client.supports("4660202350066"))
        assertTrue(!client.supports("96385074"))
    }
}
