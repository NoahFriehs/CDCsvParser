package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary.Provider
import at.msd.friehs_bicha.cdcsvparser.util.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Multi-turn conversations with tool calling, in the two protocols the app
 * speaks: the OpenAI-compatible chat API (`tools`, `tool_calls`, `role: tool`)
 * and Anthropic's Messages API (`tools`, `tool_use` / `tool_result` blocks).
 * The endpoint rules are [LlmSummary]'s. Pure, so the JVM tests pin every
 * byte that leaves the device.
 */
object LlmWire {

    data class Tool(val name: String, val description: String, val schema: JsonObject)

    /** A tool call of the model; [arguments] is a JSON object as text. */
    data class ToolCall(val id: String, val name: String, val arguments: String)

    data class ToolResult(val callId: String, val name: String, val content: String, val isError: Boolean = false)

    sealed interface Message {
        data class User(val text: String) : Message
        data class Assistant(val text: String, val calls: List<ToolCall> = emptyList()) : Message
        data class Results(val results: List<ToolResult>) : Message
    }

    sealed interface Turn {
        /** The model's final text. */
        data class Answer(val text: String) : Turn
        /** The model asks for tools ([text] = what it said alongside, often empty). */
        data class Calls(val text: String, val calls: List<ToolCall>) : Turn
        data object Refused : Turn
        data class Failed(val message: String) : Turn
    }

    internal const val MAX_TOKENS = 4096

    /** Ends the last result before a local model has to answer. */
    internal const val NO_MORE_LOOKUPS =
        "\n\n[No more lookups are possible for this question. Answer now with what you have, and say what is missing.]"

    private val json = Json { ignoreUnknownKeys = true }

    fun request(
        endpoint: LlmSummary.Endpoint,
        system: String,
        messages: List<Message>,
        tools: List<Tool>,
        /** false = no more calls: the model must answer now. */
        allowTools: Boolean = true,
        /** Server-sent events ([LlmStream]); OpenAI-compatible endpoints only. */
        stream: Boolean = false,
    ): Result<LlmSummary.Request> {
        val t = LlmSummary.target(endpoint).getOrElse { return Result.failure(it) }
        return Result.success(
            when (endpoint.provider) {
                Provider.LOCAL -> localRequest(t, system, messages, tools, allowTools, stream)
                Provider.ANTHROPIC -> anthropicRequest(t, system, messages, tools, allowTools)
            },
        )
    }

    private fun localRequest(
        t: LlmSummary.Target,
        system: String,
        messages: List<Message>,
        tools: List<Tool>,
        allowTools: Boolean,
        stream: Boolean,
    ): LlmSummary.Request {
        val forced = tools.isNotEmpty() && !allowTools
        val body = buildJsonObject {
            put("model", t.model)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", system) }
                for (m in messages) when (m) {
                    is Message.User -> addJsonObject { put("role", "user"); put("content", m.text) }
                    is Message.Assistant -> addJsonObject {
                        put("role", "assistant")
                        put("content", m.text)
                        if (m.calls.isNotEmpty()) putJsonArray("tool_calls") {
                            for (c in m.calls) addJsonObject {
                                put("id", c.id)
                                put("type", "function")
                                putJsonObject("function") {
                                    put("name", c.name)
                                    put("arguments", c.arguments)
                                }
                            }
                        }
                    }
                    is Message.Results -> for (r in m.results) addJsonObject {
                        put("role", "tool")
                        put("tool_call_id", r.callId)
                        // Only here, not in the conversation: the next question may look things up again.
                        val note = if (forced && m === messages.last() && r === m.results.last()) NO_MORE_LOOKUPS else ""
                        put("content", (if (r.isError) "error: ${r.content}" else r.content) + note)
                    }
                }
            }
            // `tool_choice: none` is not enough: with the tools in sight a local model writes the call it wants as text.
            if (tools.isNotEmpty() && allowTools) {
                putJsonArray("tools") {
                    for (tool in tools) addJsonObject {
                        put("type", "function")
                        putJsonObject("function") {
                            put("name", tool.name)
                            put("description", tool.description)
                            put("parameters", tool.schema)
                        }
                    }
                }
                put("tool_choice", "auto")
            }
            put("max_tokens", MAX_TOKENS)
            put("stream", stream)
        }
        val headers = buildMap {
            put("content-type", "application/json")
            if (stream) put("accept", "text/event-stream")
            if (t.key.isNotEmpty()) put("authorization", "Bearer ${t.key}")
        }
        return LlmSummary.Request(t.url, headers, body.toString())
    }

    private fun anthropicRequest(
        t: LlmSummary.Target,
        system: String,
        messages: List<Message>,
        tools: List<Tool>,
        allowTools: Boolean,
    ): LlmSummary.Request {
        val fallback = t.host == "api.anthropic.com" && LlmSummary.FALLBACK_MODELS.matches(t.model)
        val body = buildJsonObject {
            put("model", t.model)
            put("max_tokens", MAX_TOKENS)
            put("system", system)
            putJsonArray("messages") {
                for (m in messages) when (m) {
                    is Message.User -> addJsonObject { put("role", "user"); put("content", m.text) }
                    is Message.Assistant -> addJsonObject {
                        put("role", "assistant")
                        putJsonArray("content") {
                            if (m.text.isNotBlank()) addJsonObject { put("type", "text"); put("text", m.text) }
                            for (c in m.calls) addJsonObject {
                                put("type", "tool_use")
                                put("id", c.id)
                                put("name", c.name)
                                put("input", argumentsObject(c.arguments))
                            }
                        }
                    }
                    is Message.Results -> addJsonObject {
                        put("role", "user")
                        putJsonArray("content") {
                            for (r in m.results) addJsonObject {
                                put("type", "tool_result")
                                put("tool_use_id", r.callId)
                                put("content", r.content)
                                if (r.isError) put("is_error", true)
                            }
                        }
                    }
                }
            }
            if (tools.isNotEmpty()) {
                putJsonArray("tools") {
                    for (tool in tools) addJsonObject {
                        put("name", tool.name)
                        put("description", tool.description)
                        put("input_schema", tool.schema)
                    }
                }
                // The tools stay defined: the conversation's `tool_use` blocks refer to them.
                if (!allowTools) putJsonObject("tool_choice") { put("type", "none") }
            }
            if (LlmSummary.EFFORT_MODELS.matches(t.model)) putJsonObject("output_config") { put("effort", "medium") }
            if (fallback) put("fallbacks", "default")
        }
        val headers = buildMap {
            put("content-type", "application/json")
            put("x-api-key", t.key)
            put("anthropic-version", LlmSummary.ANTHROPIC_VERSION)
            if (fallback) put("anthropic-beta", LlmSummary.FALLBACK_BETA)
        }
        return LlmSummary.Request(t.url, headers, body.toString())
    }

    /** Reads one reply of [provider] (any status code). */
    fun parse(provider: Provider, status: Int, body: String): Turn {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (status !in 200..299 || root == null) {
            val message = LlmSummary.errorText(root)
            // A 2xx that is not JSON (e.g. a server that streams despite
            // "stream": false) would otherwise read as a bare "HTTP 200".
            return Turn.Failed(message ?: if (status in 200..299) "HTTP $status, not a JSON reply" else "HTTP $status")
        }
        return when (provider) {
            Provider.ANTHROPIC -> {
                if (root.str("stop_reason") == "refusal") return Turn.Refused
                if (root.str("stop_reason") == "max_tokens") return Turn.Failed(LlmSummary.CUT_OFF)
                val blocks = (root["content"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
                val text = blocks.filter { it.str("type") == "text" }.mapNotNull { it.str("text") }.joinToString("")
                val calls = blocks.filter { it.str("type") == "tool_use" }.mapNotNull { b ->
                    ToolCall(
                        id = b.str("id") ?: return@mapNotNull null,
                        name = b.str("name") ?: return@mapNotNull null,
                        arguments = (b["input"] as? JsonObject ?: JsonObject(emptyMap())).toString(),
                    )
                }
                turnOf(text, calls)
            }
            Provider.LOCAL -> {
                val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                // Also for a tool call: its arguments would be cut and read as none.
                if (choice?.str("finish_reason") == "length") return Turn.Failed(LlmSummary.CUT_OFF)
                val message = choice?.get("message") as? JsonObject ?: return Turn.Failed("empty answer")
                val text = LlmSummary.stripThinking(LlmSummary.contentText(message["content"]))
                val calls = (message["tool_calls"] as? JsonArray).orEmpty().mapIndexedNotNull { i, el ->
                    val c = el as? JsonObject ?: return@mapIndexedNotNull null
                    val fn = c["function"] as? JsonObject ?: return@mapIndexedNotNull null
                    // Some local servers omit the id; the result must still pair with its call.
                    ToolCall(
                        id = c.str("id")?.ifEmpty { null } ?: "call_$i",
                        name = fn.str("name") ?: return@mapIndexedNotNull null,
                        arguments = when (val a = fn["arguments"]) {
                            is JsonObject -> a.toString()
                            is JsonPrimitive -> a.contentOrNull?.ifBlank { null } ?: "{}"
                            else -> "{}"
                        },
                    )
                }
                turnOf(text, calls)
            }
        }
    }

    internal fun turnOf(text: String, calls: List<ToolCall>): Turn = when {
        calls.isNotEmpty() -> Turn.Calls(text.trim(), calls)
        text.isBlank() -> Turn.Failed("empty answer")
        else -> Turn.Answer(text.trim())
    }

    /** A call's arguments as an object; text that is no JSON object becomes {}. */
    fun argumentsObject(arguments: String): JsonObject =
        runCatching { json.parseToJsonElement(arguments) as? JsonObject }.getOrNull() ?: JsonObject(emptyMap())
}
