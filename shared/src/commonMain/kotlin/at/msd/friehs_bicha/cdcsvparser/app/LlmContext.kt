package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.LlmWire.Message
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * How much a local model can read, and what a conversation takes of it.
 * llama.cpp tells its size at `/props`; other servers do not. Pure - the
 * client only carries the bytes ([LlmClient.contextWindow]).
 */
object LlmContext {

    /** Less than that holds the tools and nothing else. */
    const val SMALLEST = 4096

    private val json = Json { ignoreUnknownKeys = true }
    private val CHAT_PATH = Regex("(/v1)?/chat/completions$", RegexOption.IGNORE_CASE)

    /** The size's request for [endpoint], or why it is unusable. */
    fun request(endpoint: LlmSummary.Endpoint): Result<LlmSummary.Request> = LlmSummary.target(endpoint).map { t ->
        // With the model's name: a server that holds several answers 0 without it.
        LlmSummary.Request(
            t.url.replace(CHAT_PATH, "") + "/props?model=" + t.model.encodeURLParameter(),
            if (t.key.isEmpty()) emptyMap() else mapOf("authorization" to "Bearer ${t.key}"),
            "",
        )
    }

    /** The tokens a `/props` reply names; null = it names none. */
    fun parse(status: Int, body: String): Int? {
        if (status !in 200..299) return null
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val settings = root["default_generation_settings"] as? JsonObject
        return ((settings?.get("n_ctx") ?: root["n_ctx"]) as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
    }

    /**
     * What is left for the conversation in a model that reads [context] tokens:
     * without the [system] prompt, the [tools] and the answer.
     */
    fun room(context: Int, system: String, tools: List<LlmWire.Tool>): Int =
        context - minOf(LlmWire.MAX_TOKENS, context / 4) - prose(system) - MESSAGE - prose(LlmWire.NO_MORE_LOOKUPS) -
            tools.sumOf { prose(it.name + it.description + it.schema) + TOOL }

    fun tokens(messages: List<Message>): Int = messages.sumOf(::tokens)

    fun tokens(message: Message): Int = when (message) {
        is Message.User -> MESSAGE + prose(message.text)
        is Message.Assistant -> MESSAGE + prose(message.text) + message.calls.sumOf { CALL + prose(it.name + it.arguments) }
        is Message.Results -> message.results.sumOf { MESSAGE + figures(it.content) }
    }

    /** A digit is a token of its own: a table has hardly more characters than tokens. */
    fun figures(text: String): Int = text.length

    private fun prose(text: String): Int = (text.length + 2) / 3

    /** What a role, a call or a tool definition adds around its text. */
    const val MESSAGE = 8
    private const val CALL = 24
    private const val TOOL = 24
}
