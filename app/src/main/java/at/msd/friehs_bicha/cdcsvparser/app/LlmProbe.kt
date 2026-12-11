package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The connection test of the AI settings: `GET …/models` on the configured
 * server, behind the same endpoint check as every request. Pure - the client
 * only carries the bytes ([LlmClient.probe]).
 */
object LlmProbe {

    sealed interface Result {
        /** The server answered; [models] may be empty (Anthropic lists, some servers do not). */
        data class Ok(val models: List<String>, val latencyMs: Long) : Result
        data class Failed(val message: String) : Result
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** The models request for [endpoint] (no body), or why it is unusable. */
    fun request(endpoint: LlmSummary.Endpoint): kotlin.Result<LlmSummary.Request> {
        val t = LlmSummary.target(endpoint, needsModel = false).getOrElse { return kotlin.Result.failure(it) }
        val headers = when (endpoint.provider) {
            LlmSummary.Provider.LOCAL -> buildMap { if (t.key.isNotEmpty()) put("authorization", "Bearer ${t.key}") }
            LlmSummary.Provider.ANTHROPIC -> mapOf("x-api-key" to t.key, "anthropic-version" to LlmSummary.ANTHROPIC_VERSION)
        }
        return kotlin.Result.success(LlmSummary.Request(modelsUrl(t.url), headers, ""))
    }

    /** `…/chat/completions` and `…/v1/messages` both list at the sibling `/models`. */
    internal fun modelsUrl(chatUrl: String): String =
        chatUrl.replace(Regex("/(chat/completions|messages)$", RegexOption.IGNORE_CASE), "/models")

    /**
     * Model ids from a models reply: OpenAI's `data[].id`, plus the `models`
     * array llama.cpp and some proxies add (`id`, `model` or `name`).
     */
    fun parse(status: Int, body: String, latencyMs: Long): Result {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (status !in 200..299) {
            val message = root?.get("error")?.let { e ->
                (e as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: (e as? JsonPrimitive)?.contentOrNull
            }
            return Result.Failed(if (message.isNullOrBlank()) "HTTP $status" else "HTTP $status: $message")
        }
        if (root == null) return Result.Failed("HTTP $status, not a JSON reply")
        val ids = listOf("data", "models")
            .flatMap { (root[it] as? JsonArray).orEmpty() }
            .mapNotNull { entry ->
                val o = entry as? JsonObject ?: return@mapNotNull null
                listOf("id", "model", "name").firstNotNullOfOrNull { k ->
                    (o[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
                }
            }
            .distinct()
        return Result.Ok(ids, latencyMs)
    }
}
