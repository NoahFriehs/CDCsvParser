package at.msd.friehs_bicha.cdcsvparser.app

import android.content.Context
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Sends a [LlmSummary] request. Blocking - call it off the main thread.
 * Own client: a local model on a phone-class host can take a minute or two
 * for a few sentences, far past the price client's timeouts.
 */
object LlmClient {

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .callTimeout(240, TimeUnit.SECONDS)
        // A redirect would carry the x-api-key header (OkHttp strips only
        // Authorization) and the summary to a host the endpoint check never
        // saw: a 3xx is a failure instead.
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    /** The endpoint from Settings, or null when none is configured. */
    fun configured(context: Context): LlmSummary.Endpoint? {
        val provider = PreferenceHelper.getLlmProvider(context) ?: return null
        val model = PreferenceHelper.getLlmModel(context).ifBlank {
            if (provider == LlmSummary.Provider.ANTHROPIC) LlmSummary.ANTHROPIC_DEFAULT_MODEL else ""
        }
        return LlmSummary.Endpoint(
            provider = provider,
            baseUrl = PreferenceHelper.getLlmBaseUrl(context),
            model = model,
            apiKey = PreferenceHelper.getLlmApiKey(context),
        )
    }

    fun send(endpoint: LlmSummary.Endpoint, system: String, user: String): LlmSummary.Reply {
        val request = LlmSummary.request(endpoint, system, user)
            .getOrElse { return LlmSummary.Reply.Failed(it.message ?: "bad endpoint") }
        return post(request).fold(
            { (code, body) -> LlmSummary.parse(endpoint.provider, code, body) },
            { LlmSummary.Reply.Failed(it.message ?: it.javaClass.simpleName) },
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
            { LlmWire.Turn.Failed(if (handle?.cancelled == true) STOPPED else it.message ?: it.javaClass.simpleName) },
        )
    }

    // A streamed round can run for minutes: no total cap, but a stall
    // between two lines still ends it. Stop cancels the call instead.
    private val streamClient: OkHttpClient = client.newBuilder()
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    /** Lets another thread stop a running [streamTurn] (the Assistant's Stop button). */
    class Handle {
        @Volatile private var call: Call? = null

        @Volatile var cancelled = false
            private set

        internal fun attach(c: Call) {
            call = c
            if (cancelled) c.cancel()
        }

        fun cancel() {
            cancelled = true
            call?.cancel()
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
        val http = try {
            Request.Builder()
                .url(request.url)
                .apply { request.headers.forEach { (k, v) -> header(k, v) } }
                .post(request.body.toRequestBody("application/json".toMediaType()))
                .build()
        } catch (e: IllegalArgumentException) {
            return LlmWire.Turn.Failed(e.message ?: "bad endpoint")
        }
        val call = streamClient.newCall(http)
        handle.attach(call)
        return try {
            call.execute().use { response ->
                val events = response.body.contentType()?.toString().orEmpty().contains("text/event-stream", ignoreCase = true)
                when {
                    !response.isSuccessful -> {
                        val body = response.body.string()
                        if (response.code == 400 && body.contains("stream", ignoreCase = true)) {
                            sendTurn(endpoint, system, messages, tools, allowTools, handle)
                        } else {
                            LlmWire.parse(endpoint.provider, response.code, body)
                        }
                    }
                    !events -> LlmWire.parse(endpoint.provider, response.code, response.body.string())
                    else -> {
                        val round = LlmStream.Round()
                        val source = response.body.source()
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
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
        } catch (e: IOException) {
            LlmWire.Turn.Failed(if (handle.cancelled) STOPPED else e.message ?: e.javaClass.simpleName)
        }
    }

    /** The failure text of a round the user stopped. */
    const val STOPPED = "stopped"

    // The connection test answers in seconds or not at all.
    private val probeClient: OkHttpClient = client.newBuilder()
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Lists the server's models - the AI settings' connection test. */
    fun probe(endpoint: LlmSummary.Endpoint): LlmProbe.Result {
        val request = LlmProbe.request(endpoint)
            .getOrElse { return LlmProbe.Result.Failed(it.message ?: "bad endpoint") }
        val started = System.nanoTime()
        val http = try {
            Request.Builder()
                .url(request.url)
                .apply { request.headers.forEach { (k, v) -> header(k, v) } }
                .get()
                .build()
        } catch (e: IllegalArgumentException) {
            return LlmProbe.Result.Failed(e.message ?: "bad endpoint")
        }
        return try {
            probeClient.newCall(http).execute().use { response ->
                LlmProbe.parse(response.code, response.body.string(), (System.nanoTime() - started) / 1_000_000)
            }
        } catch (e: IOException) {
            LlmProbe.Result.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /** The status code and body of [request]; a transport error (or a [handle] cancel) as a failure. */
    private fun post(request: LlmSummary.Request, handle: Handle? = null): Result<Pair<Int, String>> {
        val http = try {
            Request.Builder()
                .url(request.url)
                .apply { request.headers.forEach { (k, v) -> header(k, v) } }
                .post(request.body.toRequestBody("application/json".toMediaType()))
                .build()
        } catch (e: IllegalArgumentException) {
            return Result.failure(IllegalArgumentException(e.message ?: "bad endpoint"))
        }
        return try {
            val call = client.newCall(http)
            handle?.attach(call)
            call.execute().use { response -> Result.success(response.code to response.body.string()) }
        } catch (e: IOException) {
            Result.failure(e)
        }
    }
}
