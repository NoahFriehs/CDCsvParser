package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Endpoint
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Provider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmProbeTest {

    private fun local(base: String, key: String = "") = Endpoint(Provider.LOCAL, base, "", key)

    @Test
    fun modelsSitNextToTheChatEndpoint() {
        assertEquals("http://10.0.0.15:8080/v1/models", LlmProbe.request(local("10.0.0.15:8080/v1")).getOrThrow().url)
        // A pasted chat or models URL reduces to the same list.
        assertEquals(
            "http://llama:8080/v1/models",
            LlmProbe.request(local("http://llama:8080/v1/chat/completions")).getOrThrow().url,
        )
        assertEquals("http://llama:8080/v1/models", LlmProbe.request(local("http://llama:8080/v1/models")).getOrThrow().url)
        val anthropic = LlmProbe.request(Endpoint(Provider.ANTHROPIC, "", "", "sk-test")).getOrThrow()
        assertEquals("https://api.anthropic.com/v1/models", anthropic.url)
        assertEquals("sk-test", anthropic.headers["x-api-key"])
        assertEquals(LlmSummary.ANTHROPIC_VERSION, anthropic.headers["anthropic-version"])
    }

    @Test
    fun theTestNeedsNoModelButTheEndpointRules() {
        // No model yet: the test is how one gets picked.
        assertTrue(LlmProbe.request(local("http://nas:11434/v1")).isSuccess)
        assertEquals("Bearer k", LlmProbe.request(local("http://nas:11434/v1", "k")).getOrThrow().headers["authorization"])
        assertTrue(LlmProbe.request(local("http://nas:11434/v1")).getOrThrow().headers.isEmpty())
        // The same refusals as every request.
        assertEquals("http only on the local network", LlmProbe.request(local("http://example.com/v1")).exceptionOrNull()?.message)
        assertEquals("no credentials in the URL", LlmProbe.request(local("http://lan:pw@evil.com/v1")).exceptionOrNull()?.message)
        assertEquals("no endpoint", LlmProbe.request(local("")).exceptionOrNull()?.message)
        assertEquals("no key", LlmProbe.request(Endpoint(Provider.ANTHROPIC, "", "", "")).exceptionOrNull()?.message)
    }

    @Test
    fun modelIdsFromEveryServerShape() {
        // OpenAI / Ollama / LM Studio.
        assertEquals(
            LlmProbe.Result.Ok(listOf("qwen3:8b", "llama3.2"), 12),
            LlmProbe.parse(200, """{"object":"list","data":[{"id":"qwen3:8b"},{"id":"llama3.2"}]}""", 12),
        )
        // llama.cpp: both arrays, the same model twice, `models` keyed by name.
        assertEquals(
            LlmProbe.Result.Ok(listOf("qwen-4.gguf"), 5),
            LlmProbe.parse(
                200,
                """{"models":[{"name":"qwen-4.gguf","model":"qwen-4.gguf"}],"object":"list","data":[{"id":"qwen-4.gguf"}]}""",
                5,
            ),
        )
        // Blank and non-object entries are skipped; an empty list still means "connected".
        assertEquals(LlmProbe.Result.Ok(emptyList(), 1), LlmProbe.parse(200, """{"data":[{"id":" "},"x",{}]}""", 1))
    }

    @Test
    fun failuresNameTheReason() {
        assertEquals(
            LlmProbe.Result.Failed("HTTP 401: invalid x-api-key"),
            LlmProbe.parse(401, """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}""", 3),
        )
        assertEquals(LlmProbe.Result.Failed("HTTP 404"), LlmProbe.parse(404, "<html>not found</html>", 3))
        assertEquals(LlmProbe.Result.Failed("HTTP 200, not a JSON reply"), LlmProbe.parse(200, "ok", 3))
    }
}
