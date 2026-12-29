package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Endpoint
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Provider
import at.msd.friehs_bicha.cdcsvparser.assistant.AssistantTools
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LlmContextTest {

    private fun url(base: String, model: String = "qwen-4") = LlmContext.request(Endpoint(Provider.LOCAL, base, model, "")).getOrThrow().url

    @Test
    fun theSizeIsAskedAtTheServersRootForTheModel() {
        assertEquals("http://llama:8080/props?model=qwen-4", url("llama:8080/v1"))
        assertEquals("http://llama:8080/props?model=qwen-4", url("http://llama:8080/v1/chat/completions"))
        assertEquals("http://llama:8080/props?model=qwen-4", url("http://llama:8080"))
        assertEquals("https://box.example/llm/props?model=a%2Fb%3AQ4%26x", url("https://box.example/llm/v1", "a/b:Q4&x"))
        val request = LlmContext.request(Endpoint(Provider.LOCAL, "http://llama/v1", "m", "key")).getOrThrow()
        assertEquals("Bearer key", request.headers["authorization"])
        // The endpoint rules hold here, too.
        assertTrue(LlmContext.request(Endpoint(Provider.LOCAL, "http://example.com/v1", "m", "")).isFailure)
    }

    @Test
    fun onlyARealSizeCounts() {
        assertEquals(163_840, LlmContext.parse(200, """{"default_generation_settings":{"n_ctx":163840},"total_slots":2}"""))
        // A server with several models, asked without a name.
        assertNull(LlmContext.parse(200, """{"role":"router","default_generation_settings":{"params":null,"n_ctx":0}}"""))
        assertNull(LlmContext.parse(400, """{"default_generation_settings":{"n_ctx":4096}}"""))
        for (body in listOf("", "<html>", "[]", "{}", """{"default_generation_settings":[]}""", """{"n_ctx":"many"}""", """{"n_ctx":-1}""")) {
            assertNull(LlmContext.parse(200, body), body)
        }
    }

    /** Measured on a server: the tools cost 1389 tokens, a table of figures 1.06 characters per token. */
    @Test
    fun theCostIsNotEstimatedTooLow() {
        val tools = LlmContext.room(100_000, "", emptyList()) - LlmContext.room(100_000, "", AssistantTools.catalogue)
        assertTrue(tools in 1_389..2_300, "$tools")
        assertTrue(LlmContext.figures("x".repeat(1688)) >= 1590)
    }
}
