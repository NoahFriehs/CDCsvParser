package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.ToolCall
import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Turn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LlmStreamTest {

    private fun round(vararg lines: String): LlmStream.Round {
        val r = LlmStream.Round()
        for (line in lines) {
            if (LlmStream.isDone(line)) break
            LlmStream.delta(line)?.let(r::feed)
        }
        return r
    }

    private fun content(text: String) = """data: {"choices":[{"index":0,"delta":{"content":${quote(text)}}}]}"""

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    @Test
    fun linesThatCarryNothingAreSkipped() {
        assertNull(LlmStream.delta(""))
        assertNull(LlmStream.delta(": keep-alive"))
        assertNull(LlmStream.delta("event: message"))
        assertNull(LlmStream.delta("data: [DONE]"))
        assertNull(LlmStream.delta("""data: {"choices":[{"index":0,"delta":{"role":"assistant"}}]}"""))
        assertNull(LlmStream.delta("data: not json"))
        assertTrue(LlmStream.isDone("data:[DONE]"))
        assertTrue(LlmStream.isDone("  data: [DONE]  "))
    }

    @Test
    fun theAnswerGrowsLineByLine() {
        val r = LlmStream.Round()
        r.feed(LlmStream.delta(content("292.40 "))!!)
        assertEquals(LlmStream.Shown("", "292.40 "), r.shown())
        r.feed(LlmStream.delta(content("EUR."))!!)
        assertEquals("292.40 EUR.", r.shown().answer)
        assertEquals(Turn.Answer("292.40 EUR."), r.turn())
    }

    @Test
    fun thinkingIsShownApartAndNeverPartOfTheAnswer() {
        // A separate reasoning channel (llama.cpp --reasoning-format).
        val sep = round(
            """data: {"choices":[{"delta":{"reasoning_content":"Spending tool first."}}]}""",
            content("Done."),
        )
        assertEquals(LlmStream.Shown("Spending tool first.", "Done."), sep.shown())
        // Inline <think>: still open = all thinking, closed = the rest is the answer.
        val open = round(content("<think>Look up "), content("May"))
        assertEquals(LlmStream.Shown("Look up May", ""), open.shown())
        val closed = round(content("<think>Look up May</think>"), content("\n\n412 EUR."))
        assertEquals(LlmStream.Shown("Look up May", "412 EUR."), closed.shown())
        assertEquals(Turn.Answer("412 EUR."), closed.turn())
        // The template opened the tag in the prompt: text up to a bare </think> is thinking.
        assertEquals(LlmStream.Shown("hmm", " ok"), LlmStream.splitThinking("hmm</think> ok"))
    }

    @Test
    fun toolCallsArriveInFragments() {
        // OpenAI / llama.cpp: an index per fragment, id + name once, arguments in pieces.
        val indexed = round(
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c1","type":"function","function":{"name":"spending","arguments":""}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"month\":"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":1,"id":"c2","function":{"name":"net_worth","arguments":"{}"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"2026-05\"}"}}]}}]}""",
            """data: {"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
            "data: [DONE]",
        )
        assertEquals(
            Turn.Calls("", listOf(ToolCall("c1", "spending", """{"month":"2026-05"}"""), ToolCall("c2", "net_worth", "{}"))),
            indexed.turn(),
        )
        // No index and no id: a new name opens the next call; ids are made up so results still pair.
        val bare = round(
            """data: {"choices":[{"delta":{"tool_calls":[{"function":{"name":"spending","arguments":"{\"month\":\"2026-05\"}"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"function":{"name":"net_worth"}}]}}]}""",
            """data: {"choices":[{"delta":{"tool_calls":[{"function":{"name":""}}]}}]}""",
        )
        assertEquals(
            Turn.Calls("", listOf(ToolCall("call_0", "spending", """{"month":"2026-05"}"""), ToolCall("call_1", "net_worth", "{}"))),
            bare.turn(),
        )
    }

    @Test
    fun aFailureMidStreamIsNotPassedOffAsAnAnswer() {
        val r = round(content("The total is "), """data: {"error":{"message":"context size exceeded"}}""", content("412"))
        assertEquals(Turn.Failed("context size exceeded"), r.turn())
        assertEquals(Turn.Failed("proxy down"), round("""data: {"error":"proxy down"}""").turn())
        assertEquals(Turn.Failed("empty answer"), round("data: [DONE]").turn())
    }

    @Test
    fun anAnswerCutAtTheTokenCapIsAFailure() {
        val end = """data: {"choices":[{"delta":{},"finish_reason":"length"}]}"""
        assertEquals(Turn.Failed(LlmSummary.CUT_OFF), round(content("You spent 41"), end, "data: [DONE]").turn())
        // A cut tool call would run with no arguments at all.
        val call = """data: {"choices":[{"delta":{"tool_calls":[{"index":0,"id":"c","function":{"name":"transactions","arguments":"{\"ass"}}]}}]}"""
        assertEquals(Turn.Failed(LlmSummary.CUT_OFF), round(call, end).turn())
        // Thinking that never ended is no answer, whatever the server says about the end.
        assertEquals(Turn.Failed("empty answer"), round(content("<think>Look up May")).turn())
    }

    @Test
    fun anAnswerWhoseStreamEndsEarlyIsAFailure() {
        val half = round(content("You spent 41")).apply { closed() }
        assertEquals(Turn.Failed(LlmSummary.CUT_OFF), half.turn())
        // Some servers close without [DONE]: the finish reason says that the answer is whole.
        val end = """data: {"choices":[{"delta":{},"finish_reason":"stop"}]}"""
        assertEquals(Turn.Answer("412 EUR."), round(content("412 EUR."), end).apply { closed() }.turn())
        val bare = """data: {"choices":[{"finish_reason":"stop"}]}"""
        assertEquals(Turn.Answer("412 EUR."), round(content("412 EUR."), bare).apply { closed() }.turn())
        val last = """data: {"choices":[{"delta":{"content":"412 EUR."},"finish_reason":"stop"}]}"""
        assertEquals(Turn.Answer("412 EUR."), round(last).apply { closed() }.turn())
    }

    @Test
    fun aFailureOnAnErrorLineIsReadToo() {
        val line = """error: {"code":500,"message":"context size exceeded","type":"server_error"}"""
        assertEquals(Turn.Failed("context size exceeded"), round(content("The total is "), line).turn())
        assertEquals(Turn.Failed("server error"), round(content("The total is "), "error: ").turn())
    }

    @Test
    fun anExplicitNullErrorIsNoError() {
        assertEquals(Turn.Answer("ok"), round("""data: {"error":null,"choices":[{"delta":{"content":"ok"}}]}""").turn())
    }
}
