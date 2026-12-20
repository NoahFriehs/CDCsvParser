package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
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
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.Call
import retrofit2.Callback
import retrofit2.Response
import java.io.File

/** The keyed deep source against canned replies: budget and quota handling. */
class CryptoCompareHistorySourceTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val json = Json { ignoreUnknownKeys = true }

    private var today = 20_500L

    private fun ledger(file: File? = null) = CcDeepLedger(file = { file }, todayUtcDay = { today })

    /** A fresh source per pass, as the history pass builds one. */
    private fun source(api: FakeApi, ledger: CcDeepLedger) =
        CryptoCompareHistorySource(api = api, apiKey = "k", ledger = ledger)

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
        val source = CryptoCompareHistorySource(api = api, apiKey = "k", ledger = ledger())

        assertNull(source.dailyEur("CRO", 18_000, 20_000))
        assertTrue(source.passExhausted)
        assertNull(source.dailyEur("BTC", 18_000, 20_000))
        assertEquals(1, api.calls)
    }

    @Test
    fun `a 429 exhausts the pass too`() {
        val source = CryptoCompareHistorySource(api = FakeApi { error(429, overQuota) }, apiKey = "k", ledger = ledger())
        assertNull(source.dailyEur("CRO", 18_000, 20_000))
        assertTrue(source.passExhausted)
    }

    @Test
    fun `an unknown instrument is a miss for that coin only`() {
        val api = FakeApi { error(404, unknownInstrument) }
        val source = CryptoCompareHistorySource(api = api, apiKey = "k", ledger = ledger())

        assertNull(source.dailyEur("ZZZ", 18_000, 20_000))
        assertFalse(source.passExhausted)
    }

    @Test
    fun `asks the EUR index up to the window's last day in seconds`() {
        val api = FakeApi { ok(days(19_998L to 0.2, 19_999L to 0.21, 20_000L to 0.22)) }
        val source = CryptoCompareHistorySource(api = api, apiKey = "k", ledger = ledger())

        val series = source.dailyEur("CRO", 19_000, 20_000)

        assertEquals(listOf("cadli CRO-EUR 2000 ${20_000L * 86_400}"), api.asked)
        assertEquals(listOf(19_998L to 0.2, 19_999L to 0.21, 20_000L to 0.22), series)
    }

    @Test
    fun `a coin CC does not list costs one call, not one per pass`() {
        val api = FakeApi { error(404, unknownInstrument) }
        val ledger = ledger()

        assertNull(source(api, ledger).dailyEur("AMZN", 18_000, 20_000))
        assertNull(source(api, ledger).dailyEur("AMZN", 18_000, 20_000))

        assertEquals(1, api.calls)
    }

    @Test
    fun `the monthly budget holds across the per-pass sources`() {
        val api = FakeApi { ok(days(17_000L to 1.0)) }
        val ledger = ledger()

        for (pass in 0 until 10) {
            val source = source(api, ledger)
            for (coin in 0 until 10) source.dailyEur("C${pass}_$coin", 17_000, 20_000)
        }

        assertEquals(60, api.calls)
    }

    @Test
    fun `a new month gets a new budget`() {
        val api = FakeApi { ok(days(17_000L to 1.0)) }
        val ledger = ledger()
        for (pass in 0 until 7) {
            val source = source(api, ledger)
            for (coin in 0 until 10) source.dailyEur("C${pass}_$coin", 17_000, 20_000)
        }
        today += 31

        source(api, ledger).dailyEur("NEW", 17_000, 20_000)

        assertEquals(61, api.calls)
    }

    @Test
    fun `a late listing served back to its first day is not bought again`() {
        // One short page: CC reached the coin's listing day.
        val api = FakeApi { ok(days(19_000L to 0.5, 19_001L to 0.6, 19_002L to 0.7)) }
        val ledger = ledger()

        source(api, ledger).dailyEur("BEST", 18_000, 20_000)
        today += 4
        assertNull(source(api, ledger).dailyEur("BEST", 18_000, 20_004))

        assertEquals(1, api.calls)
    }

    @Test
    fun `older days than CC was asked for are still bought`() {
        val api = FakeApi { ok(days(*(0 until 2000).map { (18_001L + it) to 1.0 }.toTypedArray())) }
        val ledger = ledger()

        source(api, ledger).dailyEur("BTC", 18_001, 20_000)
        source(api, ledger).dailyEur("BTC", 17_000, 20_000)

        assertTrue(api.calls > 1)
    }

    @Test
    fun `a window older than CC's pages reach is not bought again`() {
        // Every page is full: CC has more than the pages a call may buy.
        val api = FakeApi { ok(days(*(0 until 2000).map { (15_000L + it) to 1.0 }.toTypedArray())) }
        val ledger = ledger()

        source(api, ledger).dailyEur("OLD", 10_000, 20_000)
        today += 1
        assertNull(source(api, ledger).dailyEur("OLD", 10_000, 20_001))

        assertEquals(2, api.calls)
    }

    @Test
    fun `what CC taught is kept over a restart`() {
        val file = File(tmp.newFolder(), CcDeepLedger.FILE_NAME)
        val api = FakeApi { error(404, unknownInstrument) }
        source(api, ledger(file)).dailyEur("KFEE", 18_000, 20_000)

        assertNull(source(api, ledger(file)).dailyEur("KFEE", 18_000, 20_000))
        assertEquals(1, api.calls)
    }

    @Test
    fun `a miss is asked again after a month`() {
        val api = FakeApi { error(404, unknownInstrument) }
        val ledger = ledger()
        source(api, ledger).dailyEur("NEWCOIN", 18_000, 20_000)
        today += 31

        source(api, ledger).dailyEur("NEWCOIN", 18_000, 20_031)

        assertEquals(2, api.calls)
    }

    @Test
    fun `deleting the price caches forgets what CC taught`() {
        val file = File(tmp.newFolder(), CcDeepLedger.FILE_NAME)
        val api = FakeApi { error(404, unknownInstrument) }
        val ledger = ledger(file)
        source(api, ledger).dailyEur("ZZZ", 18_000, 20_000)

        WipeEpoch.bump()
        file.delete()
        source(api, ledger).dailyEur("ZZZ", 18_000, 20_000)

        assertEquals(2, api.calls)
    }
}
