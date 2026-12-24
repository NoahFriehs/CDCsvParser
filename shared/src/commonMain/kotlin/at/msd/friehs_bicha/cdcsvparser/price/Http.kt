package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.isSecure
import io.ktor.http.takeFrom
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException

/** One prepared endpoint call; [execute] blocks the calling thread until the reply. */
fun interface ApiCall<T> {
    fun execute(): ApiResponse<T>
}

/** A reply's status, for a 2xx with content the decoded [body], else the raw [errorText]. */
class ApiResponse<T>(val code: Int, val body: T?, val errorText: String? = null) {
    val isSuccessful: Boolean get() = code in 200..299

    companion object {
        fun <T> success(body: T): ApiResponse<T> = ApiResponse(200, body)
        fun <T> error(code: Int, text: String = ""): ApiResponse<T> = ApiResponse(code, null, text)
    }
}

/** Connect, socket (per read / write) and whole-call limits in ms; null = no limit. */
data class HttpTimeouts(val connectMs: Long, val socketMs: Long, val requestMs: Long?)

/** A client that answers every status itself (no exception on a 4xx / 5xx). */
fun httpClient(engine: HttpClientEngine, timeouts: HttpTimeouts, followRedirects: Boolean): HttpClient =
    HttpClient(engine) {
        expectSuccess = false
        this.followRedirects = followRedirects
        install(HttpTimeout) {
            connectTimeoutMillis = timeouts.connectMs
            socketTimeoutMillis = timeouts.socketMs
            requestTimeoutMillis = timeouts.requestMs
        }
    }

/**
 * GETs that carry API keys. Redirects are followed here, not by the client:
 * every hop is re-keyed for its own host ([PriceApi.keyedForHost]), so a key
 * never follows a redirect to another site.
 */
class KeyedHttp(engine: HttpClientEngine, timeouts: HttpTimeouts, private val cgKey: () -> String) {

    private val client = httpClient(engine, timeouts, followRedirects = false)

    /**
     * The final status + body of a GET of [url] with [headers]. A failure
     * names the host and path only: callers log it, and the client's own
     * messages (and causes) carry the whole URL or header with the key.
     */
    fun get(url: Url, headers: Map<String, String> = emptyMap()): Pair<Int, String> =
        try {
            follow(url, headers)
        } catch (e: IOException) {
            throw withoutKey(e, url)
        } catch (e: IllegalArgumentException) {
            // A key with a character no header takes.
            throw withoutKey(e, url)
        }

    private fun withoutKey(e: Exception, url: Url) =
        IOException("${e::class.simpleName} at ${url.host}${url.encodedPath}")

    private fun follow(url: Url, headers: Map<String, String>): Pair<Int, String> = runBlocking {
        var target = url
        repeat(MAX_HOPS + 1) {
            val keyed = PriceApi.keyedForHost(target, cgKey())
            val response = client.get(keyed.url) {
                headers.forEach { (k, v) -> header(k, v) }
                keyed.headers.forEach { (k, v) -> header(k, v) }
            }
            val next = redirectTarget(response, keyed.url) ?: return@runBlocking response.status.value to response.bodyAsText()
            target = next
        }
        throw TooManyRedirects()
    }

    private fun redirectTarget(response: HttpResponse, from: Url): Url? {
        if (response.status.value !in REDIRECTS) return null
        val location = response.headers[HttpHeaders.Location] ?: return null
        return redirectedTo(from, location)
    }

    private class TooManyRedirects : IOException("too many redirects")

    private companion object {
        // OkHttp's follow-up limit, which this replaces.
        const val MAX_HOPS = 20
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}

/** Where a reply to [from] with this [location] sends the client; null = not followed. */
internal fun redirectedTo(from: Url, location: String): Url? {
    val target = URLBuilder(from).apply {
        // The location's query replaces the old one instead of joining it.
        parameters.clear()
        takeFrom(location)
    }.build()
    // The key must not go out in clear text.
    return target.takeUnless { from.protocol.isSecure() && !it.protocol.isSecure() }
}
