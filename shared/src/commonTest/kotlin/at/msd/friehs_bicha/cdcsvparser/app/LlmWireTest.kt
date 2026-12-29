package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Provider
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Message
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.ToolCall
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.ToolResult
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Turn
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Multi-turn tool-calling requests and replies in both protocols. */
class LlmWireTest {

    private fun body(r: LlmSummary.Request): JsonObject = Json.parseToJsonElement(r.body).jsonObject

    private val tool = LlmWire.Tool(
        "spending",
        "Card spending of a month",
        buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { putJsonObject("month") { put("type", "string") } }
        },
    )

    private val conversation = listOf(
        Message.User("How much did I spend in May?"),
        Message.Assistant("", listOf(ToolCall("c1", "spending", """{"month":"2026-05"}"""))),
        Message.Results(listOf(ToolResult("c1", "spending", "total 412.30 EUR"))),
    )

    @Test
    fun localRequestCarriesToolsCallsAndResults() {
        val r = LlmWire.request(
            LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.20:8080/v1", "qwen3", ""),
            "sys",
            conversation,
            listOf(tool),
        ).getOrThrow()
        assertEquals("http://192.168.1.20:8080/v1/chat/completions", r.url)
        val b = body(r)
        val messages = b["messages"]!!.jsonArray
        assertEquals(listOf("system", "user", "assistant", "tool"), messages.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        val call = messages[2].jsonObject["tool_calls"]!!.jsonArray[0].jsonObject
        assertEquals("c1", call["id"]!!.jsonPrimitive.content)
        // OpenAI carries the arguments as a JSON string.
        assertEquals("""{"month":"2026-05"}""", call["function"]!!.jsonObject["arguments"]!!.jsonPrimitive.content)
        assertEquals("c1", messages[3].jsonObject["tool_call_id"]!!.jsonPrimitive.content)
        val fn = b["tools"]!!.jsonArray[0].jsonObject["function"]!!.jsonObject
        assertEquals("spending", fn["name"]!!.jsonPrimitive.content)
        assertEquals("object", fn["parameters"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("auto", b["tool_choice"]!!.jsonPrimitive.content)
    }

    @Test
    fun aStreamedLocalRequestAsksForEventsAndIsOtherwiseTheSame() {
        val endpoint = LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.20:8080/v1", "qwen3", "")
        val plain = LlmWire.request(endpoint, "sys", conversation, listOf(tool)).getOrThrow()
        val streamed = LlmWire.request(endpoint, "sys", conversation, listOf(tool), stream = true).getOrThrow()
        assertFalse(body(plain)["stream"]!!.jsonPrimitive.content.toBoolean())
        assertTrue(body(streamed)["stream"]!!.jsonPrimitive.content.toBoolean())
        assertEquals("text/event-stream", streamed.headers["accept"])
        assertEquals(null, plain.headers["accept"])
        assertEquals(body(plain).minus("stream"), body(streamed).minus("stream"))
    }

    @Test
    fun anthropicRequestUsesBlocks() {
        val r = LlmWire.request(
            LlmSummary.Endpoint(Provider.ANTHROPIC, "", "claude-opus-5-5", "key"),
            "sys",
            conversation + Message.Results(listOf(ToolResult("c2", "x", "no such month", isError = true))),
            listOf(tool),
        ).getOrThrow()
        assertEquals("https://api.anthropic.com/v1/messages", r.url)
        assertEquals("key", r.headers["x-api-key"])
        val b = body(r)
        assertEquals("sys", b["system"]!!.jsonPrimitive.content)
        val messages = b["messages"]!!.jsonArray
        assertEquals(listOf("user", "assistant", "user", "user"), messages.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        val use = messages[1].jsonObject["content"]!!.jsonArray[0].jsonObject
        assertEquals("tool_use", use["type"]!!.jsonPrimitive.content)
        // Anthropic carries the arguments as an object.
        assertEquals("2026-05", use["input"]!!.jsonObject["month"]!!.jsonPrimitive.content)
        val result = messages[2].jsonObject["content"]!!.jsonArray[0].jsonObject
        assertEquals("c1", result["tool_use_id"]!!.jsonPrimitive.content)
        assertEquals("true", messages[3].jsonObject["content"]!!.jsonArray[0].jsonObject["is_error"]!!.jsonPrimitive.content)
        assertEquals("spending", b["tools"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue(b["tools"]!!.jsonArray[0].jsonObject.containsKey("input_schema"))
    }

    @Test
    fun endpointRulesAreTheSummarys() {
        assertTrue(
            LlmWire.request(LlmSummary.Endpoint(Provider.LOCAL, "http://example.com/v1", "m", "k"), "s", conversation, listOf(tool))
                .isFailure,
        )
        assertTrue(
            LlmWire.request(LlmSummary.Endpoint(Provider.ANTHROPIC, "", "claude-opus-5-5", ""), "s", conversation, listOf(tool))
                .isFailure,
        )
    }

    @Test
    fun localParallelToolCallsAndAMissingId() {
        val reply = """
            {"choices":[{"finish_reason":"tool_calls","message":{"role":"assistant","content":null,
             "tool_calls":[
               {"id":"call_a","type":"function","function":{"name":"net_worth","arguments":"{}"}},
               {"type":"function","function":{"name":"spending","arguments":"{\"month\":\"2026-05\"}"}}
             ]}}]}
        """.trimIndent()
        val turn = LlmWire.parse(Provider.LOCAL, 200, reply) as Turn.Calls
        assertEquals(listOf("call_a", "call_1"), turn.calls.map { it.id })
        assertEquals("""{"month":"2026-05"}""", turn.calls[1].arguments)
    }

    @Test
    fun localAnswerStripsThinking() {
        val reply = """{"choices":[{"message":{"role":"assistant","content":"<think>hmm</think>You spent 412.30 EUR."}}]}"""
        assertEquals(Turn.Answer("You spent 412.30 EUR."), LlmWire.parse(Provider.LOCAL, 200, reply))
    }

    @Test
    fun anthropicToolUseAndAnswer() {
        val calls = """
            {"content":[{"type":"text","text":"Let me look."},
              {"type":"tool_use","id":"toolu_1","name":"spending","input":{"month":"2026-05"}}],
             "stop_reason":"tool_use"}
        """.trimIndent()
        val turn = LlmWire.parse(Provider.ANTHROPIC, 200, calls) as Turn.Calls
        assertEquals("Let me look.", turn.text)
        assertEquals("""{"month":"2026-05"}""", turn.calls.single().arguments)
        assertEquals(
            Turn.Answer("412.30 EUR."),
            LlmWire.parse(Provider.ANTHROPIC, 200, """{"content":[{"type":"text","text":"412.30 EUR."}],"stop_reason":"end_turn"}"""),
        )
        assertEquals(Turn.Refused, LlmWire.parse(Provider.ANTHROPIC, 200, """{"content":[],"stop_reason":"refusal"}"""))
    }

    @Test
    fun errorsAndEmptyAnswers() {
        assertEquals(
            Turn.Failed("tools are not supported"),
            LlmWire.parse(Provider.LOCAL, 400, """{"error":{"message":"tools are not supported"}}"""),
        )
        assertEquals(Turn.Failed("HTTP 502"), LlmWire.parse(Provider.LOCAL, 502, "<html>"))
        assertEquals(Turn.Failed("HTTP 200, not a JSON reply"), LlmWire.parse(Provider.LOCAL, 200, "data: {\"choices\":[]}\n\ndata: [DONE]"))
        assertEquals(Turn.Failed("empty answer"), LlmWire.parse(Provider.LOCAL, 200, """{"choices":[{"message":{"content":""}}]}"""))
        assertFalse(LlmWire.argumentsObject("not json").containsKey("x"))
    }

    @Test
    fun aForcedAnswerOfALocalModelHasNoToolsAndSaysWhy() {
        val local = body(
            LlmWire.request(
                LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.20:8080/v1", "qwen3", ""),
                "sys",
                conversation,
                listOf(tool),
                allowTools = false,
            ).getOrThrow(),
        )
        // With the tools in sight local models write the call they want as text into the answer.
        assertFalse("tool_choice" in local)
        assertFalse("tools" in local)
        val result = local["messages"]!!.jsonArray.last().jsonObject["content"]!!.jsonPrimitive.content
        assertTrue(result.startsWith("total 412.30 EUR\n"), result)
        assertTrue("No more lookups" in result, result)
    }

    @Test
    fun onlyTheLastResultSaysThatNoMoreLookupsArePossible() {
        val endpoint = LlmSummary.Endpoint(Provider.LOCAL, "http://192.168.1.20:8080/v1", "qwen3", "")
        val results = Message.Results(listOf(ToolResult("c1", "spending", "a"), ToolResult("c2", "spending", "b")))
        val forced = body(LlmWire.request(endpoint, "sys", conversation + results, listOf(tool), allowTools = false).getOrThrow())
        val said = forced["messages"]!!.jsonArray.map { "No more lookups" in it.jsonObject["content"]!!.jsonPrimitive.content }
        assertEquals(listOf(false, false, false, false, false, true), said)
        // Neither while lookups are possible, nor for a model that never had any.
        assertFalse("No more lookups" in LlmWire.request(endpoint, "sys", conversation, listOf(tool)).getOrThrow().body)
        assertFalse("No more lookups" in LlmWire.request(endpoint, "sys", conversation, emptyList(), allowTools = false).getOrThrow().body)
    }

    @Test
    fun aForcedAnswerOfAnthropicKeepsTheToolsButForbidsCalls() {
        val anthropic = body(
            LlmWire.request(
                LlmSummary.Endpoint(Provider.ANTHROPIC, "", "claude-opus-5-5", "key"),
                "sys",
                conversation,
                listOf(tool),
                allowTools = false,
            ).getOrThrow(),
        )
        assertEquals("none", anthropic["tool_choice"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(1, anthropic["tools"]!!.jsonArray.size)
    }

    @Test
    fun aReplyCutAtTheTokenCapIsAFailure() {
        val cut = Turn.Failed(LlmSummary.CUT_OFF)
        assertEquals(cut, LlmWire.parse(Provider.LOCAL, 200, """{"choices":[{"finish_reason":"length","message":{"content":"You spent 41"}}]}"""))
        assertEquals(cut, LlmWire.parse(Provider.ANTHROPIC, 200, """{"stop_reason":"max_tokens","content":[{"type":"text","text":"You spent 41"}]}"""))
        assertEquals(
            LlmSummary.Reply.Failed(LlmSummary.CUT_OFF),
            LlmSummary.parse(Provider.LOCAL, 200, """{"choices":[{"finish_reason":"length","message":{"content":"You spent 41"}}]}"""),
        )
        assertEquals(
            LlmSummary.Reply.Failed(LlmSummary.CUT_OFF),
            LlmSummary.parse(Provider.ANTHROPIC, 200, """{"stop_reason":"max_tokens","content":[{"type":"text","text":"You spent 41"}]}"""),
        )
    }

    /** Some servers send content as parts, or an error message that is an object: a reply, not a crash. */
    @Test
    fun anUnexpectedFieldTypeNeverThrows() {
        val parts = """{"choices":[{"message":{"content":[{"type":"text","text":"Hello"}]}}]}"""
        assertEquals(LlmSummary.Reply.Text("Hello"), LlmSummary.parse(Provider.LOCAL, 200, parts))
        assertEquals(Turn.Answer("Hello"), LlmWire.parse(Provider.LOCAL, 200, parts))
        val error = """{"error":{"message":{"code":1}}}"""
        assertEquals(LlmSummary.Reply.Failed("HTTP 500"), LlmSummary.parse(Provider.LOCAL, 500, error))
        assertEquals(Turn.Failed("HTTP 500"), LlmWire.parse(Provider.LOCAL, 500, error))
        assertEquals(LlmProbe.Result.Failed("HTTP 500"), LlmProbe.parse(500, error, 1))
    }
}
