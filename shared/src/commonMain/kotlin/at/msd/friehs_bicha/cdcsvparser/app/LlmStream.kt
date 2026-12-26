package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * A streamed OpenAI-compatible reply (`"stream": true`, server-sent events):
 * one `data:` line per fragment, `data: [DONE]` at the end. [Round] collects
 * one model round into the same [LlmWire.Turn] the blocking path returns, and
 * says what to show meanwhile. Pure, so the JVM tests pin the parsing.
 */
object LlmStream {

    /** A piece of a tool call; id and name come once, arguments in several pieces. */
    data class CallFragment(val index: Int?, val id: String?, val name: String?, val arguments: String?)

    /** What one `data:` line carried; [error] = the server failed mid-stream. */
    data class Delta(
        val content: String? = null,
        /** Thinking sent apart from the answer (llama.cpp `--reasoning-format`, DeepSeek). */
        val reasoning: String? = null,
        val calls: List<CallFragment> = emptyList(),
        val error: String? = null,
        /** The model stopped at its token cap. */
        val cut: Boolean = false,
        /** The model said why it stopped: nothing follows. */
        val finished: Boolean = false,
    )

    private val json = Json { ignoreUnknownKeys = true }

    fun isDone(line: String): Boolean {
        val t = line.trim()
        return t.startsWith("data:") && t.removePrefix("data:").trim() == "[DONE]"
    }

    /** The fragment of one SSE line; null = nothing to use (comments, blank lines, `[DONE]`). */
    fun delta(line: String): Delta? {
        val trimmed = line.trim()
        // Some llama.cpp versions put the bare error object on a line of its own kind.
        if (trimmed.startsWith("error:")) {
            val body = runCatching { json.parseToJsonElement(trimmed.removePrefix("error:").trim()) }.getOrNull()
            return Delta(error = errorText(body))
        }
        if (!trimmed.startsWith("data:") || isDone(trimmed)) return null
        val root = runCatching { json.parseToJsonElement(trimmed.removePrefix("data:").trim()).jsonObject }
            .getOrNull() ?: return null
        // {"error": {...}} and, from some proxies, {"error": "text"}.
        root["error"]?.takeIf { it !is JsonNull }?.let { return Delta(error = errorText(it)) }
        val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val reason = choice.str("finish_reason")?.takeIf { it.isNotEmpty() }
        val cut = reason == "length"
        val finished = reason != null
        val delta = choice["delta"] as? JsonObject ?: return if (finished) Delta(cut = cut, finished = true) else null
        val calls = (delta["tool_calls"] as? JsonArray).orEmpty().mapNotNull { el ->
            val c = el as? JsonObject ?: return@mapNotNull null
            val fn = c["function"] as? JsonObject
            CallFragment(
                index = (c["index"] as? JsonPrimitive)?.intOrNull,
                id = c.str("id"),
                name = fn?.str("name"),
                arguments = fn?.str("arguments"),
            )
        }
        val content = delta.str("content")
        val reasoning = delta.str("reasoning_content") ?: delta.str("reasoning")
        if (content == null && reasoning == null && calls.isEmpty() && !finished) return null
        return Delta(content, reasoning, calls, cut = cut, finished = finished)
    }

    /** The message of an error object or a plain text; "server error" without one. */
    private fun errorText(error: JsonElement?): String {
        val message = ((error as? JsonObject)?.get("message") ?: error) as? JsonPrimitive
        return message?.contentOrNull?.takeIf { it.isNotBlank() } ?: "server error"
    }

    /** The running state of one round, as the screen shows it. */
    data class Shown(val reasoning: String, val answer: String)

    /** Collects one model round; not thread-safe (one reader thread feeds it). */
    class Round {
        private val content = StringBuilder()
        private val reasoning = StringBuilder()
        private val calls = Calls()
        private var error: String? = null
        private var cut = false
        private var finished = false

        fun feed(d: Delta) {
            d.content?.let { content.append(it) }
            d.reasoning?.let { reasoning.append(it) }
            d.calls.forEach { calls.feed(it) }
            if (error == null) error = d.error
            if (d.cut) cut = true
            if (d.finished) finished = true
        }

        /**
         * The connection ended without the closing `[DONE]`: whole only if
         * the model had said that it was finished.
         */
        fun closed() {
            if (!finished) cut = true
        }

        /** The thinking and the answer so far; inline `<think>` text counts as thinking. */
        fun shown(): Shown {
            val split = splitThinking(content.toString())
            val thinking = listOf(reasoning.toString(), split.reasoning).filter { it.isNotBlank() }.joinToString("\n")
            return Shown(thinking.trim(), split.answer.trimStart())
        }

        /** The finished round; a mid-stream error wins over a half answer. */
        fun turn(): LlmWire.Turn {
            error?.let { return LlmWire.Turn.Failed(it) }
            if (cut) return LlmWire.Turn.Failed(LlmSummary.CUT_OFF)
            return LlmWire.turnOf(LlmSummary.stripThinking(content.toString()), calls.finish())
        }
    }

    /**
     * Inline thinking: `<think>…</think>` before the answer, or - when the
     * chat template opened the tag in the prompt - text up to a bare
     * `</think>`. An unclosed `<think>` is still thinking.
     */
    internal fun splitThinking(raw: String): Shown {
        val open = raw.indexOf("<think>")
        val close = raw.indexOf("</think>")
        return when {
            close >= 0 -> Shown(
                raw.substring(if (open in 0 until close) open + "<think>".length else 0, close),
                raw.substring(close + "</think>".length),
            )
            open >= 0 -> Shown(raw.substring(open + "<think>".length), raw.substring(0, open))
            else -> Shown("", raw)
        }
    }

    /**
     * Tool calls arriving in fragments. Servers that send an `index` per
     * fragment get one slot per index; without it a new id or name opens the
     * next call and plain argument pieces continue the last one.
     */
    private class Calls {
        private class Slot {
            var id: String? = null
            var name: String? = null
            val args = StringBuilder()
        }

        private val slots = linkedMapOf<Int, Slot>()

        fun feed(f: CallFragment) {
            val slot = slotFor(f)
            if (slot.id == null) slot.id = f.id?.takeIf { it.isNotEmpty() }
            if (slot.name == null) slot.name = f.name?.takeIf { it.isNotEmpty() }
            f.arguments?.let { slot.args.append(it) }
        }

        private fun slotFor(f: CallFragment): Slot {
            if (f.index != null) return slots.getOrPut(f.index) { Slot() }
            val last = slots.values.lastOrNull()
            val newCall = last == null ||
                (f.id != null && last.id != null && f.id != last.id) ||
                (f.name != null && last.name != null && f.name != last.name)
            if (!newCall) return last
            return Slot().also { slots[(slots.keys.maxOrNull() ?: -1) + 1] = it }
        }

        /** The dispatchable calls: a call without a name cannot run. */
        fun finish(): List<LlmWire.ToolCall> =
            slots.entries.mapNotNull { (index, slot) ->
                val name = slot.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                // Some local servers omit the id; the result must still pair with its call.
                LlmWire.ToolCall(slot.id ?: "call_$index", name, slot.args.toString().ifBlank { "{}" })
            }
    }
}
