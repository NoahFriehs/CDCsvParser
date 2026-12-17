package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Timeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response

/** The keyed deep source against canned replies: budget and quota handling. */
class CryptoCompareHistorySourceTest {

    private val json = Json { ignoreUnknownKeys = true }

    /** The Data API's quota reply (captured 2026-12-17, message shortened). */
    private val overQuota = "{\"Data\":[],\"Err\":{\"type\":99,\"message\":\"Rate limit excedeed.\"}}"

    private val unknownInstrument = "{\"Data\":[],\"Err\":{\"type\":1,\"message\":\"Invalid: instrument parameter.\"," +
        "\"other_info\":{\"param\":\"instrument\",\"values\":[\"ZZZ-EUR\"]}}}"

    private class FakeApi(private val reply: () -> Response<JsonElement>) : CryptoCompareDeepApi {
        val asked = ArrayList<String>()
        val calls get() = asked.size
        override fun historicalDays(market: String, instrument: String, limit: Int, toTs: Long, apiKey: String): Call<JsonElement> {
            asked.add("$market $instrument $limit $toTs")
            return FakeCall(reply())
        }
    }

    private fun ok(body: String): Response<JsonElement> = Response.success(json.parseToJsonElement(body))

    private fun error(code: Int, body: String): Response<JsonElement> =
        Response.error(code, body.toResponseBody("application/json".toMediaType()))

    private fun days(vararg dayClose: Pair<Long, Double>) = dayClose.joinToString(",", "{\"Data\":[", "]}") { (day, close) ->
        "{\"UNIT\":\"DAY\",\"TIMESTAMP\":${day * 86_400},\"INSTRUMENT\":\"CRO-EUR\",\"CLOSE\":$close,\"VOLUME\":5.0}"
    }

    private class FakeCall(private val response: Response<JsonElement>) : Call<JsonElement> {
        override fun execute(): Response<JsonElement> = response
        override fun enqueue(callback: Callback<JsonElement>) = callback.onResponse(this, response)
        override fun isExecuted() = true
        override fun cancel() {}
        override fun isCanceled() = false
        override fun clone(): Call<JsonElement> = FakeCall(response)
        override fun request(): Request = Request.Builder().url("https://example.invalid/").build()
        override fun timeout(): Timeout = Timeout.NONE
    }

    @Test
    fun `a quota reply exhausts the pass instead of reading as a missing coin`() {
        val api = FakeApi { ok(overQuota) }
        val source = CryptoCompareHistorySource(api = api, apiKey = "k")

        assertNull(source.dailyEur("CRO", 18_000, 20_000))
        assertTrue(source.passExhausted)
        assertNull(source.dailyEur("BTC", 18_000, 20_000))
        assertEquals(1, api.calls)
    }

    @Test
    fun `a 429 exhausts the pass too`() {
        val source = CryptoCompareHistorySource(api = FakeApi { error(429, overQuota) }, apiKey = "k")
        assertNull(source.dailyEur("CRO", 18_000, 20_000))
        assertTrue(source.passExhausted)
    }

    @Test
    fun `an unknown instrument is a miss for that coin only`() {
        val api = FakeApi { error(404, unknownInstrument) }
        val source = CryptoCompareHistorySource(api = api, apiKey = "k")

        assertNull(source.dailyEur("ZZZ", 18_000, 20_000))
        assertFalse(source.passExhausted)
    }

    @Test
    fun `asks the EUR index up to the window's last day in seconds`() {
        val api = FakeApi { ok(days(19_998L to 0.2, 19_999L to 0.21, 20_000L to 0.22)) }
        val source = CryptoCompareHistorySource(api = api, apiKey = "k")

        val series = source.dailyEur("CRO", 19_000, 20_000)

        assertEquals(listOf("cadli CRO-EUR 2000 ${20_000L * 86_400}"), api.asked)
        assertEquals(listOf(19_998L to 0.2, 19_999L to 0.21, 20_000L to 0.22), series)
    }
}
