package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.str
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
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
 * The wrap-up's optional text summary: the prompt (aggregates only - no
 * merchants, no transactions) and the wire format of the two supported
 * protocols. Local models speak the OpenAI-compatible chat API (llama.cpp,
 * Ollama, LM Studio, vLLM); the cloud path is Anthropic's Messages API.
 * Pure, so the JVM tests pin every byte that leaves the device.
 */
object LlmSummary {

    enum class Provider { LOCAL, ANTHROPIC }

    data class Endpoint(
        val provider: Provider,
        val baseUrl: String,
        val model: String,
        val apiKey: String,
        /** What the model can read, as the user set it; null = ask the server ([LlmClient.contextWindow]). */
        val contextTokens: Int? = null,
    )

    /** One HTTP request, ready for any client. */
    data class Request(val url: String, val headers: Map<String, String>, val body: String)

    sealed interface Reply {
        data class Text(val text: String) : Reply
        data object Refused : Reply
        data class Failed(val message: String) : Reply
    }

    const val ANTHROPIC_BASE = "https://api.anthropic.com"
    const val ANTHROPIC_DEFAULT_MODEL = "claude-opus-5-5"
    internal const val ANTHROPIC_VERSION = "2023-06-01"
    internal const val FALLBACK_BETA = "server-side-fallback-2026-07-01"

    // Room for the model's thinking (Anthropic) or a local reasoning
    // model's think block before the few sentences of the answer.
    private const val MAX_TOKENS = 4096

    // Models that take output_config.effort, and the ones Anthropic serves
    // server-side refusal fallbacks for.
    internal val EFFORT_MODELS = Regex("^claude-(opus|sonnet|haiku|fable|mythos)-[5-9].*")
    internal val FALLBACK_MODELS = Regex("^claude-(opus-5|fable-5|sonnet-5-5).*")

    private val json = Json { ignoreUnknownKeys = true }

    /** The failure of an answer that stopped at the token cap: half a figure list reads like a whole one. */
    const val CUT_OFF = "answer cut off"

    /** What the summary is written from: figures already on the wrap-up screen. */
    data class Facts(
        val month: String,
        val spentEur: Double,
        val payments: Int,
        val previousSpentEur: Double,
        /** Localized category label -> EUR, largest first. */
        val categories: List<Pair<String, Double>>,
        /** Localized category label, spent, limit. */
        val budgets: List<Triple<String, Double, Double>>,
        val pnlEur: Double?,
        val investedEur: Double,
        val rewards: Int,
        val rewardsEur: Double,
        /** Asset label (what it is, e.g. "BTC (crypto)", "<fund> (ETF or stock)") -> price change as a fraction. */
        val movers: List<Pair<String, Double>>,
        /** The last day in the figures while the month still runs; null = a complete month. */
        val runningUntil: String? = null,
        /** Coins without a price: in neither the invested nor the rewards figure. */
        val leftOut: List<String> = emptyList(),
    )

    fun systemPrompt(language: String): String =
        "You write a short monthly money recap for the owner of a personal finance app. " +
            "Use only the figures you are given and never invent numbers. " +
            "No investment advice. Plain text, 3 to 5 sentences, no headings or lists. " +
            "Write in $language."

    fun userPrompt(f: Facts): String = buildString {
        appendLine("Month: ${f.month}" + f.runningUntil?.let { " (still running, figures up to $it)" }.orEmpty())
        append("Spending (card and bank): ${eur(f.spentEur)} in ${f.payments} payments")
        if (f.previousSpentEur > 0.0) append(
            if (f.runningUntil == null) {
                " (previous month ${eur(f.previousSpentEur)})"
            } else {
                " (the full previous month: ${eur(f.previousSpentEur)} - not comparable yet)"
            },
        )
        appendLine()
        if (f.categories.isNotEmpty()) {
            appendLine("Top categories: " + f.categories.take(5).joinToString { "${it.first} ${eur(it.second)}" })
        }
        if (f.budgets.isNotEmpty()) {
            appendLine("Budgets: " + f.budgets.joinToString { "${it.first} ${eur(it.second)} of ${eur(it.third)}" })
        }
        f.pnlEur?.let { appendLine("Portfolio profit in the month: ${eur(it)}") }
        // The portfolio mixes coins and funds: never call it all "crypto".
        appendLine("Money invested (crypto, ETFs and stocks): ${eur(f.investedEur)}")
        appendLine("Rewards: ${f.rewards} worth ${eur(f.rewardsEur)} at today's price")
        if (f.leftOut.isNotEmpty()) appendLine("Left out of invested and rewards for want of a price: " + f.leftOut.joinToString())
        if (f.movers.isNotEmpty()) {
            appendLine("Biggest price moves: " + f.movers.joinToString { "${it.first} ${pct(it.second)}" })
        }
    }.trimEnd()

    /**
     * The request for [endpoint], or the reason it is unusable ([target]).
     */
    fun request(endpoint: Endpoint, system: String, user: String): Result<Request> {
        val t = target(endpoint).getOrElse { return Result.failure(it) }
        return Result.success(
            when (endpoint.provider) {
                Provider.LOCAL -> localRequest(t.url, t.model, t.key, system, user)
                Provider.ANTHROPIC -> anthropicRequest(t.url, t.host, t.model, t.key, system, user)
            },
        )
    }

    /** A checked endpoint: the full URL, its host, the model and the key. */
    internal data class Target(val url: String, val host: String, val model: String, val key: String)

    /**
     * The checked target of [endpoint], or the reason it is unusable. Plain
     * http is only accepted for hosts on the device's own network, so a key
     * never crosses the internet unencrypted; Anthropic needs a key. The
     * connection test runs before a model is picked ([needsModel] false).
     */
    internal fun target(endpoint: Endpoint, needsModel: Boolean = true): Result<Target> {
        val base = endpoint.baseUrl.trim().trimEnd('/')
            .let { if (it.isNotEmpty() && !it.contains("://")) "http://$it" else it }
        val model = endpoint.model.trim()
        if (needsModel && model.isEmpty()) return Result.failure(IllegalArgumentException("no model"))
        val url = when (endpoint.provider) {
            Provider.LOCAL -> when {
                base.isEmpty() -> return Result.failure(IllegalArgumentException("no endpoint"))
                base.endsWith("/chat/completions", ignoreCase = true) -> base
                // A pasted URL of another server endpoint reduces to its base.
                else -> "${PASTED_ENDPOINTS.replace(base, "").trimEnd('/')}/chat/completions"
            }
            Provider.ANTHROPIC -> {
                val b = base.ifEmpty { ANTHROPIC_BASE }
                when {
                    b.endsWith("/v1/messages") -> b
                    b.endsWith("/v1") -> "$b/messages"
                    else -> "$b/v1/messages"
                }
            }
        }
        // Checked before the host: `http://lan:x@evil.com` would otherwise
        // read as the single-label (local) host `lan`.
        val authority = url.substringAfter("://").substringBefore('/')
        if ('@' in authority) return Result.failure(IllegalArgumentException("no credentials in the URL"))
        if ('?' in url || '#' in url) return Result.failure(IllegalArgumentException("no query in the URL"))
        val host = hostOf(url) ?: return Result.failure(IllegalArgumentException("bad endpoint"))
        // Resolvers read `134744072`, `0x08080808` and `010.0.0.1` as addresses, and not all as the same one.
        if (isNumeric(host) && ipv4(host) == null) return Result.failure(IllegalArgumentException("bad endpoint"))
        // OkHttp throws on a port outside 1..65535 instead of failing the request.
        val hostPort = authority.substringAfter("]")
        if (':' in hostPort && hostPort.substringAfter(':').toIntOrNull() !in 1..65535) {
            return Result.failure(IllegalArgumentException("bad port"))
        }
        if (url.startsWith("http://", ignoreCase = true)) {
            if (!isLocalHost(host)) return Result.failure(IllegalArgumentException("http only on the local network"))
        } else if (!url.startsWith("https://", ignoreCase = true)) {
            return Result.failure(IllegalArgumentException("bad endpoint"))
        }
        val key = endpoint.apiKey.trim()
        if (endpoint.provider == Provider.ANTHROPIC && key.isEmpty()) {
            return Result.failure(IllegalArgumentException("no key"))
        }
        // The client would refuse it with a message that quotes the whole key.
        if (key.any { it !in '!'..'~' }) return Result.failure(IllegalArgumentException("bad key"))
        return Result.success(Target(url, host, model, key))
    }

    private fun localRequest(url: String, model: String, key: String, system: String, user: String): Request {
        val body = buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", system) }
                addJsonObject { put("role", "user"); put("content", user) }
            }
            put("max_tokens", MAX_TOKENS)
            put("stream", false)
        }
        val headers = buildMap {
            put("content-type", "application/json")
            if (key.isNotEmpty()) put("authorization", "Bearer $key")
        }
        return Request(url, headers, body.toString())
    }

    private fun anthropicRequest(
        url: String,
        host: String,
        model: String,
        key: String,
        system: String,
        user: String,
    ): Request {
        // Server-side fallbacks exist only on Anthropic's own API.
        val fallback = host == "api.anthropic.com" && FALLBACK_MODELS.matches(model)
        val body = buildJsonObject {
            put("model", model)
            put("max_tokens", MAX_TOKENS)
            put("system", system)
            putJsonArray("messages") {
                addJsonObject { put("role", "user"); put("content", user) }
            }
            if (EFFORT_MODELS.matches(model)) putJsonObject("output_config") { put("effort", "low") }
            if (fallback) put("fallbacks", "default")
        }
        val headers = buildMap {
            put("content-type", "application/json")
            put("x-api-key", key)
            put("anthropic-version", ANTHROPIC_VERSION)
            if (fallback) put("anthropic-beta", FALLBACK_BETA)
        }
        return Request(url, headers, body.toString())
    }

    /** Reads a response of [provider] (any status code) into a [Reply]. */
    fun parse(provider: Provider, status: Int, body: String): Reply {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (status !in 200..299 || root == null) {
            val message = errorText(root)
            // A 2xx that is not JSON (e.g. a server that streams despite
            // "stream": false) would otherwise read as a bare "HTTP 200".
            return Reply.Failed(message ?: if (status in 200..299) "HTTP $status, not a JSON reply" else "HTTP $status")
        }
        return when (provider) {
            Provider.ANTHROPIC -> {
                if (root.str("stop_reason") == "refusal") return Reply.Refused
                if (root.str("stop_reason") == "max_tokens") return Reply.Failed(CUT_OFF)
                val text = (root["content"] as? JsonArray).orEmpty()
                    .mapNotNull { it as? JsonObject }
                    .filter { it.str("type") == "text" }
                    .mapNotNull { it.str("text") }
                    .joinToString("")
                textOrFailed(text)
            }
            Provider.LOCAL -> {
                val choice = (root["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                if (choice?.str("finish_reason") == "length") return Reply.Failed(CUT_OFF)
                textOrFailed(stripThinking(contentText((choice?.get("message") as? JsonObject)?.get("content"))))
            }
        }
    }

    private fun textOrFailed(text: String): Reply =
        text.trim().let { if (it.isEmpty()) Reply.Failed("empty answer") else Reply.Text(it) }

    /** Local reasoning models (Qwen, DeepSeek) put their thinking inline; an unclosed block is thinking to the end. */
    internal fun stripThinking(text: String): String =
        text.replace(Regex("(?s)<think>.*?</think>"), "").replace(Regex("(?s)^.*</think>"), "").replace(Regex("(?s)<think>.*$"), "")

    /** An error reply's text: `{"error": {"message": ...}}` or `{"error": "..."}`. */
    internal fun errorText(root: JsonObject?): String? =
        ((root?.get("error") as? JsonObject)?.str("message") ?: root?.str("error"))?.takeIf { it.isNotBlank() }

    /** A message's `content`: a text, or a list of parts with their texts. */
    internal fun contentText(content: JsonElement?): String = when (content) {
        is JsonPrimitive -> content.contentOrNull.orEmpty()
        is JsonArray -> content.mapNotNull { (it as? JsonObject)?.str("text") }.joinToString("")
        else -> ""
    }

    fun hostOf(url: String): String? =
        Regex("^[a-zA-Z]+://(\\[[^]]+]|[^/:?#]+)").find(url)?.groupValues?.get(1)
            ?.removePrefix("[")?.removeSuffix("]")?.lowercase()

    /** Server endpoints other than chat whose URL gets pasted as the base. */
    private val PASTED_ENDPOINTS = Regex("/(completions|models|health)/*$", RegexOption.IGNORE_CASE)

    /**
     * Loopback, private ranges (incl. CGNAT / Tailscale), link-local, LAN
     * suffixes and single-label names (`llama`, `nas` - only the LAN's
     * mDNS / search domains resolve those). IPv4 literals are matched
     * octet by octet, so `10.evil.example` is a public name. A number is an
     * address, never a name.
     */
    internal fun isLocalHost(host: String): Boolean {
        val h = host
        if (isNumeric(h)) return ipv4(h)?.let(::isLocalIpv4) ?: false
        // The client turns percent signs and foreign digits into plain ones: what was judged here would not be what is dialled.
        if (':' !in h && !h.all { it in 'a'..'z' || it in '0'..'9' || it in "-._" }) return false
        if (h == "localhost" || LOCAL_SUFFIXES.any { h.endsWith(it) }) return true
        if (h.isNotEmpty() && '.' !in h && ':' !in h) return true
        if (h.contains(':')) {
            return h == "::1" || h.startsWith("fd") || h.startsWith("fc") ||
                (h.length >= 3 && h.startsWith("fe") && h[2] in '8'..'b')
        }
        return false
    }

    private fun isLocalIpv4(o: List<Int>): Boolean =
        o[0] == 127 || o[0] == 10 ||
            (o[0] == 172 && o[1] in 16..31) ||
            (o[0] == 192 && o[1] == 168) ||
            (o[0] == 169 && o[1] == 254) ||
            (o[0] == 100 && o[1] in 64..127)

    /** A host that ends in a number, decimal or `0x...`: resolvers take it for an IPv4 address. */
    private fun isNumeric(host: String): Boolean {
        if (':' in host) return false
        val last = host.trimEnd('.').substringAfterLast('.')
        return last.isNotEmpty() && last.all { it in '0'..'9' } ||
            last.startsWith("0x") && last.drop(2).all { it in '0'..'9' || it in 'a'..'f' }
    }

    /** The four numbers of a plain `a.b.c.d`; null for every other way to write an address. */
    private fun ipv4(host: String): List<Int>? {
        val parts = host.split('.')
        if (parts.size != 4 || parts.any { it.length !in 1..3 || (it.length > 1 && it[0] == '0') }) return null
        return parts.map { part -> part.toIntOrNull()?.takeIf { it in 0..255 } ?: return null }
    }

    private val LOCAL_SUFFIXES = listOf(".local", ".lan", ".home.arpa", ".internal")

    private fun eur(v: Double) = Fmt.fixed(v, 2) + " EUR"
    private fun pct(v: Double) = Fmt.signedFixed(v * 100.0, 2) + " %"
}
