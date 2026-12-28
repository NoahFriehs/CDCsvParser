package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.price.ApiCall
import at.msd.friehs_bicha.cdcsvparser.price.ApiResponse
import at.msd.friehs_bicha.cdcsvparser.price.PriceApi
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.coroutines.runBlocking
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Which closes a watched, compared or back-tested symbol is measured by. */
class BenchmarkPricesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val asked = ArrayList<String>()
    private val day = 86_400L
    private val isin = "US67066G1040"

    /** NVDA's ten for one: 1200 before it, 120 after, as traded; Yahoo sends the closes already divided. */
    private val split = """{"chart":{"result":[{"meta":{"currency":"EUR","regularMarketPrice":125.0},
        "timestamp":[${19_880 * day + 30_000},${19_890 * day + 30_000}],
        "events":{"splits":{"${19_885 * day}":{"date":${19_885 * day},"numerator":10,"denominator":1}}},
        "indicators":{"quote":[{"close":[120.0,125.0]}]}}]}}"""

    @Before
    fun setUp() {
        AppDirs.init(Path(tmp.root.path))
        StockPriceStore.clear()
        StockPriceStore.yahoo = object : PriceApi.YahooApi {
            override fun chart(symbol: String, period1: Long, period2: Long, interval: String, userAgent: String): ApiCall<JsonElement> = ApiCall {
                asked += symbol
                ApiResponse.success(Json.parseToJsonElement(split))
            }

            override fun search(query: String, count: Int, newsCount: Int, userAgent: String): ApiCall<JsonElement> =
                ApiCall { ApiResponse.success(Json.parseToJsonElement("""{"quotes":[]}""")) }
        }
    }

    @After
    fun tearDown() {
        StockPriceStore.clear()
        StockPriceStore.yahoo = PriceApi.yahoo
    }

    /** The pass publishes a security's closes as quoted: across a split they are no course. */
    @Test
    fun aHeldSecurityIsMeasuredOverItsSplit() = runBlocking {
        StockPriceStore.refreshSync(listOf(isin))
        val quoted = mapOf(isin to DailyPrices(19_890, StockPriceStore.quotedHistory().getValue(isin)))
        assertEquals(1200.0, quoted.getValue(isin).points.first().second, 1e-6)
        val closes = benchmarkPrices(isin, quoted, 30).orEmpty()
        assertEquals(125.0 / 120.0, closes.last().second / closes.first().second, 1e-9)
    }

    /** SUI is no row of the static table, but a coin the app knows: Sun Communities must not answer for it. */
    @Test
    fun aKnownCoinOutsideTheStaticTableIsNoStock() {
        val table = { symbol: String -> if (symbol == "BTC") 50_000.0 else 0.0 }
        assertEquals(listOf(true, true, true), listOf("BTC", "SUI", "LINK").map { pricedAsCoin(it, table) })
        assertEquals(listOf(false, false, false), listOf("NVDA", "EUNL.DE", "BTC-USD").map { pricedAsCoin(it, table) })
    }
}
