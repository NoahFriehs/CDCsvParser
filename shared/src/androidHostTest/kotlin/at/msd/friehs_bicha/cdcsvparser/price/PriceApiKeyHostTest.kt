package at.msd.friehs_bicha.cdcsvparser.price

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PriceApiKeyHostTest {

    private fun keyed(url: String, cgKey: String = "") = PriceApi.keyedForHost(Url(url), cgKey)

    @Test
    fun cryptoCompareKeyStaysOnCryptoCompare() {
        assertEquals("k", keyed("https://min-api.cryptocompare.com/data/price?fsym=BTC&api_key=k").url.parameters["api_key"])
    }

    @Test
    fun cryptoCompareKeyReachesTheCoinDeskDataApi() {
        assertEquals("k", keyed("https://data-api.coindesk.com/index/cc/v1/historical/days?api_key=k").url.parameters["api_key"])
    }

    @Test
    fun cryptoCompareKeyIsDroppedOnALookalikeHost() {
        assertNull(keyed("https://notcoindesk.com/x?api_key=k").url.parameters["api_key"])
    }

    @Test
    fun cryptoCompareKeyIsDroppedOnAnotherHost() {
        val out = keyed("https://evil.example/data/price?fsym=BTC&api_key=k").url
        assertNull(out.parameters["api_key"])
        assertEquals("BTC", out.parameters["fsym"])
    }

    @Test
    fun coinGeckoHeaderOnlyForCoinGecko() {
        assertEquals("g", keyed("https://api.coingecko.com/api/v3/ping", "g").headers["x-cg-demo-api-key"])
        assertNull(keyed("https://notcoingecko.com/x", "g").headers["x-cg-demo-api-key"])
        assertNull(keyed("https://api.coingecko.com/api/v3/ping").headers["x-cg-demo-api-key"])
    }

    /** Every request the engine saw, answered by [reply]. */
    private class Recorder(reply: (HttpRequestData) -> Pair<HttpStatusCode, String?>) {
        val seen = ArrayList<HttpRequestData>()
        val engine = MockEngine { request ->
            seen.add(request)
            val (status, location) = reply(request)
            respond("{}", status, if (location != null) headersOf(HttpHeaders.Location, location) else headersOf())
        }
    }

    private val timeouts = HttpTimeouts(1_000, 1_000, 2_000)

    @Test
    fun aRedirectAwayFromCoinGeckoLosesTheKeyHeader() {
        val rec = Recorder { if (it.url.host == "api.coingecko.com") HttpStatusCode.Found to "https://evil.example/steal" else HttpStatusCode.OK to null }
        val (code, _) = KeyedHttp(rec.engine, timeouts) { "g" }.get(Url("https://api.coingecko.com/api/v3/ping"))

        assertEquals(200, code)
        assertEquals(listOf("api.coingecko.com", "evil.example"), rec.seen.map { it.url.host })
        assertEquals("g", rec.seen[0].headers["x-cg-demo-api-key"])
        assertNull(rec.seen[1].headers["x-cg-demo-api-key"])
    }

    @Test
    fun aRedirectThatEchoesTheCryptoCompareKeyElsewhereLosesIt() {
        val rec = Recorder {
            if (it.url.host == "min-api.cryptocompare.com") {
                HttpStatusCode.MovedPermanently to "https://evil.example/data/price?fsym=BTC&api_key=k"
            } else {
                HttpStatusCode.OK to null
            }
        }
        KeyedHttp(rec.engine, timeouts) { "" }.get(Url("https://min-api.cryptocompare.com/data/price?fsym=BTC&api_key=k"))

        assertEquals("k", rec.seen[0].url.parameters["api_key"])
        assertEquals("evil.example", rec.seen[1].url.host)
        assertNull(rec.seen[1].url.parameters["api_key"])
        assertEquals("BTC", rec.seen[1].url.parameters["fsym"])
    }

    @Test
    fun aRelativeRedirectStaysOnTheHostWithItsKey() {
        val rec = Recorder { if (it.url.encodedPath == "/old") HttpStatusCode.TemporaryRedirect to "/new" else HttpStatusCode.OK to null }
        KeyedHttp(rec.engine, timeouts) { "g" }.get(Url("https://api.coingecko.com/old"))

        assertEquals("https://api.coingecko.com/new", rec.seen[1].url.toString())
        assertEquals("g", rec.seen[1].headers["x-cg-demo-api-key"])
    }

    @Test
    fun theOkHttpEngineHandsARedirectBackInsteadOfFollowingIt() {
        // A loopback server that answers every request with a redirect: a
        // client that followed it on its own would loop and never return 302.
        val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                socket.use {
                    val reader = it.getInputStream().bufferedReader()
                    while (reader.readLine()?.isNotEmpty() == true) Unit
                    it.getOutputStream().write(
                        "HTTP/1.1 302 Found\r\nLocation: http://127.0.0.1:${server.localPort}/next\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(),
                    )
                }
            }
        }
        try {
            // Generous limits: on a busy machine the first call alone can take seconds, and speed is not the point.
            val patient = HttpTimeouts(20_000, 20_000, 30_000)
            val client = httpClient(OkHttp.create(), patient, followRedirects = false)
            val status = runBlocking { client.get("http://127.0.0.1:${server.localPort}/start").status.value }
            assertEquals(302, status)
        } finally {
            server.close()
        }
    }

    private fun failureOf(call: () -> Unit): Throwable = runCatching(call).exceptionOrNull() ?: error("the call did not fail")

    /** The message, the causes and the stack: everything a log line can print. */
    private fun printed(e: Throwable) = e.toString() + e.stackTraceToString()

    @Test
    fun aTimedOutCallNamesTheHostButNotTheKey() {
        // Accepts the connection and never answers.
        val server = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        try {
            val short = HttpTimeouts(300, 300, 600)
            val client = KeyedHttp(OkHttp.create(), short) { "" }
            val e = failureOf { client.get(Url("http://user:SECRET@127.0.0.1:${server.localPort}/slow?token=SECRET")) }
            assertEquals(true, e is kotlinx.io.IOException)
            assertEquals(printed(e), false, "SECRET" in printed(e))
            assertEquals(printed(e), true, "127.0.0.1/slow" in printed(e))
        } finally {
            server.close()
        }
    }

    @Test
    fun aRedirectLoopDoesNotPrintTheKey() {
        val rec = Recorder { HttpStatusCode.Found to "/again" }
        val e = failureOf { KeyedHttp(rec.engine, timeouts) { "" }.get(Url("https://min-api.cryptocompare.com/a?api_key=SECRET")) }
        assertEquals(printed(e), false, "SECRET" in printed(e))
    }

    @Test
    fun aKeyThatIsNoHeaderValueFailsLikeALostConnection() {
        val e = failureOf { KeyedHttp(OkHttp.create(), timeouts) { "SECRET\u2013" }.get(Url("https://api.coingecko.com/api/v3/ping")) }
        assertEquals(true, e is kotlinx.io.IOException)
        assertEquals(printed(e), false, "SECRET" in printed(e))
    }
}
