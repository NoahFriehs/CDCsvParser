package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.util.ConcurrentMap
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.price.HttpTimeouts
import at.msd.friehs_bicha.cdcsvparser.price.httpClient
import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.content.TextContent
import io.ktor.http.withCharset
import io.ktor.utils.io.charsets.Charsets
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource
import at.msd.friehs_bicha.cdcsvparser.price.httpEngine

/**
 * Sends a [LlmSummary] request. Blocking - call it off the main thread.
 * Own clients: a local model on a phone-class host can take a minute or two
 * for a few sentences, far past the price client's timeouts. None follows a
 * redirect: it would carry the x-api-key header and the summary to a host
 * the endpoint check never saw, so a 3xx is a failure instead.
 */
object LlmClient {

    private val client: HttpClient = httpClient(httpEngine(), HttpTimeouts(10_000, 180_000, 240_000), followRedirects = false)

    /** The endpoint from Settings, or null when none is configured. */
    fun configured(): LlmSummary.Endpoint? {
        val provider = ServicePrefs.llmProvider ?: return null
        val model = ServicePrefs.llmModel.ifBlank {
            if (provider == LlmSummary.Provider.ANTHROPIC) LlmSummary.ANTHROPIC_DEFAULT_MODEL else ""
        }
        return LlmSummary.Endpoint(
            provider = provider,
            baseUrl = ServicePrefs.llmBaseUrl,
            model = model,
            apiKey = ServicePrefs.llmApiKey,
            contextTokens = ServicePrefs.llmContextTokens.takeIf { provider == LlmSummary.Provider.LOCAL },
        )
    }

    fun send(endpoint: LlmSummary.Endpoint, system: String, user: String): LlmSummary.Reply {
        val request = LlmSummary.request(endpoint, system, user)
            .getOrElse { return LlmSummary.Reply.Failed(it.message ?: "bad endpoint") }
        return post(request).fold(
            { (code, body) -> LlmSummary.parse(endpoint.provider, code, body) },
            { LlmSummary.Reply.Failed(it.message ?: it::class.simpleName.orEmpty()) },
        )
    }

    /**
     * One round of a tool-calling conversation ([LlmWire]); [handle] lets
     * another thread stop it mid-request (the round then fails as [STOPPED]).
     */
    fun sendTurn(
        endpoint: LlmSummary.Endpoint,
        system: String,
        messages: List<LlmWire.Message>,
        tools: List<LlmWire.Tool>,
        allowTools: Boolean = true,
        handle: Handle? = null,
    ): LlmWire.Turn {
        if (handle?.cancelled == true) return LlmWire.Turn.Failed(STOPPED)
        val request = LlmWire.request(endpoint, system, messages, tools, allowTools)
            .getOrElse { return LlmWire.Turn.Failed(it.message ?: "bad endpoint") }
        return post(request, handle).fold(
            { (code, body) -> LlmWire.parse(endpoint.provider, code, body) },
            { LlmWire.Turn.Failed(if (handle?.cancelled == true) STOPPED else it.message ?: it::class.simpleName.orEmpty()) },
        )
    }

    // A streamed round can run for minutes: no total cap, but a stall
    // between two lines still ends it. Stop cancels the call instead.
    private val streamClient: HttpClient = httpClient(httpEngine(), HttpTimeouts(10_000, 180_000, null), followRedirects = false)

    /** Lets another thread stop a running [streamTurn] (the Assistant's Stop button). */
    class Handle {
        @Volatile private var job: Job? = null

        @Volatile var cancelled = false
            private set

        internal fun attach(j: Job) {
            job = j
            if (cancelled) j.cancel()
        }

        fun cancel() {
            cancelled = true
            job?.cancel()
        }
    }

    /**
     * One streamed round of an OpenAI-compatible tool conversation: [onShown]
     * gets the thinking and the answer so far after every line (the caller
     * throttles), the result is the same [LlmWire.Turn] as [sendTurn]'s. A
     * server that answers with one JSON body instead of events is read as
     * that; one that refuses `stream` gets the round again without it.
     */
    fun streamTurn(
        endpoint: LlmSummary.Endpoint,
        system: String,
        messages: List<LlmWire.Message>,
        tools: List<LlmWire.Tool>,
        allowTools: Boolean,
        handle: Handle,
        onShown: (LlmStream.Shown) -> Unit,
    ): LlmWire.Turn {
        if (handle.cancelled) return LlmWire.Turn.Failed(STOPPED)
        val request = LlmWire.request(endpoint, system, messages, tools, allowTools, stream = true)
            .getOrElse { return LlmWire.Turn.Failed(it.message ?: "bad endpoint") }
        val url = httpUrl(request.url) ?: return LlmWire.Turn.Failed("bad endpoint")
        return try {
            runBlocking {
                handle.attach(coroutineContext.job)
                streamClient.preparePost { json(url, request) }.execute { response ->
                    val code = response.status.value
                    val events = response.headers[HttpHeaders.ContentType].orEmpty().contains("text/event-stream", ignoreCase = true)
                    when {
                        code !in 200..299 -> {
                            val body = response.bodyAsText()
                            if (code == 400 && body.contains("stream", ignoreCase = true)) {
                                sendTurn(endpoint, system, messages, tools, allowTools, handle)
                            } else {
                                LlmWire.parse(endpoint.provider, code, body)
                            }
                        }
                        !events -> LlmWire.parse(endpoint.provider, code, response.bodyAsText())
                        else -> {
                            val round = LlmStream.Round()
                            val source = response.bodyAsChannel()
                            while (true) {
                                val line = source.readUTF8Line()
                                if (line == null) {
                                    round.closed()
                                    break
                                }
                                if (LlmStream.isDone(line)) break
                                val delta = LlmStream.delta(line) ?: continue
                                round.feed(delta)
                                if (delta.error != null) break
                                onShown(round.shown())
                            }
                            round.turn()
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            LlmWire.Turn.Failed(STOPPED)
        } catch (e: IOException) {
            LlmWire.Turn.Failed(if (handle.cancelled) STOPPED else e.message ?: e::class.simpleName.orEmpty())
        }
    }

    /** The failure text of a round the user stopped. */
    const val STOPPED = "stopped"

    // The connection test answers in seconds or not at all.
    private val probeClient: HttpClient = httpClient(httpEngine(), HttpTimeouts(10_000, 15_000, 30_000), followRedirects = false)

    /** Lists the server's models - the AI settings' connection test. */
    fun probe(endpoint: LlmSummary.Endpoint): LlmProbe.Result {
        val request = LlmProbe.request(endpoint)
            .getOrElse { return LlmProbe.Result.Failed(it.message ?: "bad endpoint") }
        val started = TimeSource.Monotonic.markNow()
        val url = httpUrl(request.url) ?: return LlmProbe.Result.Failed("bad endpoint")
        return try {
            runBlocking {
                val response = probeClient.get(url) { request.headers.forEach { (k, v) -> header(k, v) } }
                LlmProbe.parse(response.status.value, response.bodyAsText(), started.elapsedNow().inWholeMilliseconds)
            }
        } catch (e: IOException) {
            LlmProbe.Result.Failed(e.message ?: e::class.simpleName.orEmpty())
        }
    }

    // Asked before a question: a server that does not answer at once is not worth the wait.
    private val contextClient: HttpClient = httpClient(httpEngine(), HttpTimeouts(3_000, 5_000, 5_000), followRedirects = false)

    /** What the servers said, by address and model, null = no size; kept shortly, a server may start again with another one. */
    private val contextSizes = ConcurrentMap<String, Pair<Int?, TimeSource.Monotonic.ValueTimeMark>>()

    /**
     * The tokens the model of [endpoint] can read: the user's own number, else
     * what a local server says; null = not known. Blocking, a few seconds at most;
     * [handle] lets another thread stop it. [again] = ask even if the answer is known.
     */
    fun contextWindow(endpoint: LlmSummary.Endpoint, handle: Handle? = null, again: Boolean = false): Int? {
        if (endpoint.provider != LlmSummary.Provider.LOCAL) return null
        endpoint.contextTokens?.let { return it }
        val request = LlmContext.request(endpoint).getOrNull() ?: return null
        val url = httpUrl(request.url) ?: return null
        if (!again) contextSizes[request.url]?.let { (size, at) -> if (at.elapsedNow() < CONTEXT_KEPT) return size }
        if (handle?.cancelled == true) return null
        val size = try {
            runBlocking {
                handle?.attach(coroutineContext.job)
                val response = contextClient.get(url) { request.headers.forEach { (k, v) -> header(k, v) } }
                LlmContext.parse(response.status.value, response.bodyAsText())
            }
        } catch (_: CancellationException) {
            return null   // stopped: says nothing about the server
        } catch (_: IOException) {
            // Kept like a size: a server that is slow to refuse must not cost every question its wait.
            null
        }
        contextSizes[request.url] = size to TimeSource.Monotonic.markNow()
        return size
    }

    private val CONTEXT_KEPT = 1.minutes

    /** The status code and body of [request]; a transport error (or a [handle] cancel) as a failure. */
    private fun post(request: LlmSummary.Request, handle: Handle? = null): Result<Pair<Int, String>> {
        val url = httpUrl(request.url) ?: return Result.failure(IllegalArgumentException("bad endpoint"))
        return try {
            runBlocking {
                handle?.attach(coroutineContext.job)
                val response = client.post { json(url, request) }
                Result.success(response.status.value to response.bodyAsText())
            }
        } catch (e: CancellationException) {
            Result.failure(IOException(STOPPED))
        } catch (e: IOException) {
            Result.failure(e)
        }
    }

    /** An http(s) URL with a host, else null. */
    private fun httpUrl(text: String): Url? =
        runCatching { Url(text) }.getOrNull()?.takeIf { it.protocol.name in setOf("http", "https") && it.host.isNotEmpty() }

    /** A JSON POST of [request]'s body with its headers (the content type comes with the body). */
    private fun HttpRequestBuilder.json(url: Url, request: LlmSummary.Request) {
        url(url)
        request.headers.forEach { (k, v) -> if (!k.equals(HttpHeaders.ContentType, ignoreCase = true)) header(k, v) }
        setBody(TextContent(request.body, ContentType.Application.Json.withCharset(Charsets.UTF_8)))
    }
}
