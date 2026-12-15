package pl.jldgroup.ember.net

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import pl.jldgroup.ember.R
import pl.jldgroup.ember.settings.ClaudeModel

class AnthropicClientTest {

    private val server = MockWebServer()
    private var key = "sk-ant-test"
    private var model = ClaudeModel.HAIKU

    @Before fun start() = server.start()
    @After fun stop() = server.shutdown()

    private fun client() = AnthropicClient({ key }, { model }, server.url("/").toString().trimEnd('/'))
    private fun fix(text: String = "tekst") = runBlocking { client().magicFix(text, "SYSTEM") }
    private fun reply(code: Int, body: String) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))
    private fun answer(text: String, stop: String = "end_turn") =
        reply(200, """{"stop_reason":"$stop","content":[{"type":"text","text":"$text"}]}""")
    private fun error(code: Int, message: String) =
        reply(code, """{"type":"error","error":{"type":"x","message":"$message"}}""")
    private fun sentBody() = server.takeRequest().let { it to JSONObject(it.body.readUtf8()) }

    @Test
    fun `sends a valid Haiku request`() {
        answer("ok")
        assertEquals(ApiResult.Ok("ok"), fix())
        val (req, body) = sentBody()
        assertEquals("/v1/messages", req.path)
        assertEquals("sk-ant-test", req.getHeader("x-api-key"))
        assertEquals("2026-10-21", req.getHeader("anthropic-version"))
        assertNull(req.getHeader("anthropic-beta"))
        assertEquals("claude-haiku-5-5", body.getString("model"))
        assertEquals("SYSTEM", body.getString("system"))
        assertEquals("disabled", body.getJSONObject("thinking").getString("type"))
        assertEquals("low", body.getJSONObject("output_config").getString("effort"))
        // both are rejected by the API for Haiku 5.5
        assertFalse(body.has("temperature"))
        assertFalse(body.has("fallbacks"))
    }

    @Test
    fun `each model switches thinking off its own way`() {
        model = ClaudeModel.SONNET
        answer("ok"); fix()
        val (sonnetReq, sonnet) = sentBody()
        assertEquals("between_tools", sonnet.getJSONObject("thinking").getString("type"))
        assertEquals("default", sonnet.getString("fallbacks"))
        assertEquals("server-side-fallback-2026-07-01", sonnetReq.getHeader("anthropic-beta"))

        model = ClaudeModel.OPUS
        answer("ok"); fix()
        assertFalse(sentBody().second.has("thinking"))
    }

    @Test
    fun `picks text blocks and skips thinking`() {
        reply(
            200,
            """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":"","signature":"s"},
               {"type":"text","text":"Dzień "},{"type":"text","text":"dobry"}]}"""
        )
        assertEquals(ApiResult.Ok("Dzień dobry"), fix())
    }

    @Test
    fun `refusals, truncation and empty answers never replace the text`() {
        reply(200, """{"stop_reason":"refusal","content":[]}""")
        assertTrue(fix() is ApiResult.Err)
        answer("ucięty teks", stop = "max_tokens")
        assertTrue(fix() is ApiResult.Err)
        answer("")
        assertTrue(fix() is ApiResult.Err)
    }

    @Test
    fun `retries without tuning when the API rejects it`() {
        error(400, "thinking: not supported")
        answer("ok")
        assertEquals(ApiResult.Ok("ok"), fix())
        server.takeRequest()
        val body = sentBody().second
        assertFalse(body.has("thinking"))
        assertFalse(body.has("output_config"))
    }

    @Test
    fun `bad key and empty account are reported at once`() {
        error(401, "invalid x-api-key")
        assertEquals(ApiResult.Err(uiText(R.string.err_bad_api_key, "Anthropic"), false), fix())
        error(400, "Your credit balance is too low to access the Anthropic API.")
        assertEquals(ApiResult.Err(uiText(R.string.err_no_funds, "Anthropic"), false), fix())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `an overloaded server is retried`() {
        error(529, "Overloaded")
        answer("ok")
        assertEquals(ApiResult.Ok("ok"), fix())
    }

    @Test
    fun `a malformed key never shows up in the message`() {
        key = "sk-ant-tajnyżółw"
        val r = fix() as ApiResult.Err
        assertFalse(r.message.toString().contains("tajny"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `connection test asks for the selected model`() {
        model = ClaudeModel.SONNET
        reply(200, "{}")
        assertTrue(runBlocking { client().testConnection() } is ApiResult.Ok)
        assertEquals("/v1/models/claude-sonnet-5-5", server.takeRequest().path)
    }
}
