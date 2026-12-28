package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.io.files.Path
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The stock price store over fake endpoints. */
class StockPriceStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val day = 86_400L
    private val isin = "IE00B4L5Y983"

    /** Symbol -> its chart reply; a symbol without one is unknown (404). */
    private val charts = HashMap<String, String>()
    private var listing = ""

    /** Symbols whose chart answers with a server error. */
    private val failing = HashSet<String>()
    private var searchCode = 200
    private val asked = ArrayList<String>()
    private var searches = 0

    private fun json(text: String): ApiResponse<JsonElement> = ApiResponse.success(Json.parseToJsonElement(text))

    private fun chart(price: Double, vararg closes: Pair<Long, Double>) =
        """{"chart":{"result":[{"meta":{"currency":"EUR","regularMarketPrice":$price},"timestamp":[${closes.joinToString(",") { "${it.first * day + 30_000}" }}],
        "indicators":{"quote":[{"close":[${closes.joinToString(",") { "${it.second}" }}]}]}}]}}"""

    @Before
    fun setUp() {
        AppDirs.init(Path(tmp.root.path))
        StockPriceStore.clear()
        StockPriceStore.yahoo = object : PriceApi.YahooApi {
            override fun chart(symbol: String, period1: Long, period2: Long, interval: String, userAgent: String): ApiCall<JsonElement> = ApiCall {
                asked += "$symbol $period1"
                if (symbol in failing) return@ApiCall ApiResponse.error(502, "")
                charts[symbol]?.let(::json) ?: ApiResponse.error(404, "{}")
            }

            override fun search(query: String, count: Int, newsCount: Int, userAgent: String): ApiCall<JsonElement> = ApiCall {
                searches++
                if (searchCode != 200) return@ApiCall ApiResponse.error(searchCode, "")
                json("""{"quotes":[{"symbol":"$listing","exchange":"GER","quoteType":"ETF"}]}""")
            }
        }
        StockPriceStore.onvista = object : PriceApi.OnvistaApi {
            override fun search(value: String, limit: Int, userAgent: String): ApiCall<JsonElement> = ApiCall { ApiResponse.error(404, "{}") }
            override fun snapshot(kind: String, isin: String, userAgent: String): ApiCall<JsonElement> = ApiCall { ApiResponse.error(404, "{}") }
        }
    }

    @After
    fun tearDown() {
        StockPriceStore.clear()
        StockPriceStore.yahoo = PriceApi.yahoo
        StockPriceStore.onvista = PriceApi.onvista
    }

    /** The file as an app start an hour later reads it. */
    private fun ageAnHour() = StockPriceStore.rewriteForTest { it.copy(fetchedAtSec = it.fetchedAtSec - 3600) }

    @Test
    fun aRenamedListingIsLookedUpAgain() {
        listing = "OLD.DE"
        charts["OLD.DE"] = chart(80.0, 20_000L to 79.0)
        assertTrue(StockPriceStore.refreshSync(listOf(isin)))
        assertEquals(80.0, StockPriceStore.currentPrices().getValue(isin), 0.0)

        charts.clear()
        listing = "NEW.DE"
        charts["NEW.DE"] = chart(90.0, 20_001L to 89.0)
        ageAnHour()
        assertTrue(StockPriceStore.refreshSync(listOf(isin)))
        assertEquals(90.0, StockPriceStore.currentPrices().getValue(isin), 0.0)
        // The closes of the old listing stay.
        assertEquals(listOf(20_000L to 79.0, 20_001L to 89.0), StockPriceStore.quotedHistory().getValue(isin))
    }

    /** The screens ask again with every price publish: a ticker nobody lists must not cost two calls each time. */
    @Test
    fun anUnknownTickerIsNotLookedUpAgainAtOnce() {
        listing = "SOMETHING.ELSE"
        repeat(3) { assertFalse(StockPriceStore.refreshSync(listOf("TAO"))) }
        assertEquals(listOf("TAO 0"), asked)
        assertEquals(1, searches)
        // "Delete price caches" is a fresh start.
        StockPriceStore.clear()
        StockPriceStore.refreshSync(listOf("TAO"))
        assertEquals(2, searches)
    }

    /** An ISIN is always unknown to the chart; the listing found for it failing once says nothing about the fund. */
    @Test
    fun aListingThatFailsOnceIsAskedAgainSoon() {
        var now = 1_800_000_000_000L
        StockPriceStore.clock = { now }
        try {
            listing = "FUND.DE"
            failing += "FUND.DE"
            assertFalse(StockPriceStore.refreshSync(listOf(isin)))
            failing.clear()
            charts["FUND.DE"] = chart(80.0, 20_000L to 79.0)
            now += 16 * 60_000
            assertTrue(StockPriceStore.refreshSync(listOf(isin)))
            // Refused searches are no "nobody lists it" either.
            StockPriceStore.clear()
            searchCode = 401
            assertFalse(StockPriceStore.refreshSync(listOf(isin)))
            searchCode = 200
            now += 16 * 60_000
            assertTrue(StockPriceStore.refreshSync(listOf(isin)))
        } finally {
            StockPriceStore.clock = System::currentTimeMillis
        }
    }

    @Test
    fun aPriceNobodyQuotesAnyMoreIsMarked() {
        listing = "OLD.DE"
        charts["OLD.DE"] = chart(80.0, 20_000L to 79.0)
        StockPriceStore.refreshSync(listOf(isin))
        charts.clear()
        ageAnHour()
        StockPriceStore.refreshSync(listOf(isin))
        assertEquals(80.0, StockPriceStore.currentPrices().getValue(isin), 0.0)
        assertTrue(StockPriceStore.isEstimated(isin))
    }

    @Test
    fun ratesFiledUnderTheUtcDayAreReadAgainOnce() {
        charts["USDEUR=X"] = chart(0.9, 20_000L to 0.8, 20_001L to 0.9)
        StockPriceStore.refreshFxSync("USD")
        // As an older build stored them: no mark, one day early.
        StockPriceStore.rewriteForTest { it.copy(fetchedAtSec = it.fetchedAtSec - 3600, daily = mapOf(19_999L to 0.8, 20_000L to 0.9), exchangeDays = false) }
        asked.clear()
        StockPriceStore.refreshFxSync("USD")
        assertEquals(listOf("USDEUR=X 0"), asked)
        assertEquals(mapOf(20_000L to 0.8, 20_001L to 0.9), StockPriceStore.fxTables().getValue("USD"))
    }
}
