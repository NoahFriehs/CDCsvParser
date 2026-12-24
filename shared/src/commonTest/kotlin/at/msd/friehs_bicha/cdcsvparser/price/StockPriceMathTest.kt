package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The pure half of the stock pricing: the Yahoo reply parser and the EUR conversion. */
class StockPriceMathTest {

    private fun parse(text: String) = StockPriceMath.parseChart(Json.parseToJsonElement(text))

    @Test
    fun parsesTheChartReply() {
        // Shape as served 2026-11-29 (trimmed): a null close on a halted day.
        val chart = parse(
            """{"chart":{"result":[{"meta":{"currency":"USD","regularMarketPrice":358.54},
            "timestamp":[1795530600,1795617000,1795703400],
            "indicators":{"quote":[{"close":[343.83,null,344.63]}],"adjclose":[{}]}}],"error":null}}""",
        )
        assertNotNull(chart)
        assertEquals("USD", chart!!.currency)
        assertEquals(358.54, chart.price, 0.0)
        assertEquals(listOf(1795530600L / 86400 to 343.83, 1795703400L / 86400 to 344.63), chart.closes)
    }

    @Test
    fun rejectsTheErrorReply() {
        assertNull(parse("""{"chart":{"result":null,"error":{"code":"Not Found","description":"No data found"}}}"""))
        assertNull(parse("""{"chart":{"result":[{"meta":{"currency":"EUR"}}]}}"""))
    }

    @Test
    fun aReplyWithoutHistoryStillCarriesThePrice() {
        val chart = parse("""{"chart":{"result":[{"meta":{"currency":"EUR","regularMarketPrice":165.46}}]}}""")
        assertEquals(165.46, chart!!.price, 0.0)
        assertTrue(chart.closes.isEmpty())
    }

    @Test
    fun minorUnits() {
        assertEquals("GBP" to 0.01, StockPriceMath.normalizeCurrency("GBp"))
        assertEquals("GBP" to 0.01, StockPriceMath.normalizeCurrency("GBX"))
        assertEquals("ZAR" to 0.01, StockPriceMath.normalizeCurrency("ZAc"))
        assertEquals("GBP" to 1.0, StockPriceMath.normalizeCurrency("GBP"))
        assertEquals("EUR" to 1.0, StockPriceMath.normalizeCurrency("EUR"))
    }

    @Test
    fun convertsDayByDayWithTheRateValidThen() {
        val closes = listOf(10L to 100.0, 11L to 110.0, 13L to 120.0)
        // Rates from day 11 on; day 10 back-fills with the first rate, day 13 holds day 12's.
        val fx = listOf(11L to 0.9, 12L to 0.8)
        assertEquals(
            listOf(10L to 90.0, 11L to 99.0, 13L to 96.0),
            StockPriceMath.toEur(closes, 1.0, fx).map { it.first to (it.second * 1e9).roundToLong() / 1e9 },
        )
        assertEquals(listOf(10L to 1.0), StockPriceMath.toEur(listOf(10L to 100.0), 0.01, null))
        assertTrue(StockPriceMath.toEur(closes, 1.0, emptyList()).isEmpty())
    }

    private fun json(text: String) = Json.parseToJsonElement(text)

    @Test
    fun onvistaSearchTermDropsTheExchangeSuffix() {
        assertEquals("VWCE", StockPriceMath.onvistaSearchTerm("VWCE.DE"))
        assertEquals("AAPL", StockPriceMath.onvistaSearchTerm("AAPL"))
    }

    @Test
    fun onvistaCandidatesKeepStocksAndFundsInOrder() {
        // Shape as served 2026-11-30 (trimmed).
        val reply = json(
            """{"list":[{"entityType":"STOCK","isin":"US0378331005","symbol":"APC"},
            {"entityType":"INDEX","isin":"CH0506678488"},
            {"entityType":"FUND","isin":"IE00BK5BQT80"},
            {"entityType":"STOCK"}]}""",
        )
        assertEquals(
            listOf("stocks" to "US0378331005", "funds" to "IE00BK5BQT80"),
            StockPriceMath.onvistaCandidates(reply),
        )
        assertTrue(StockPriceMath.onvistaCandidates(json("""{"error":1}""")).isEmpty())
    }

    @Test
    fun onvistaEurQuotePrefersXetraThenTradegateThenAnyEurVenue() {
        val usdHome = """{"last":355.92,"isoCurrency":"USD","market":{"name":"Nasdaq"}}"""
        val all = json(
            """{"quote":$usdHome,"quoteList":{"list":[
            {"last":325.6,"isoCurrency":"EUR","market":{"name":"Tradegate BSX"}},
            {"last":327.35,"isoCurrency":"EUR","market":{"name":"Xetra"}},
            $usdHome]}}""",
        )
        assertEquals(327.35, StockPriceMath.onvistaEurQuote(all)!!, 0.0)
        val noXetra = json(
            """{"quoteList":{"list":[{"last":326.5,"isoCurrency":"EUR","market":{"name":"Frankfurt"}},
            {"last":325.6,"isoCurrency":"EUR","market":{"name":"Tradegate BSX"}}]}}""",
        )
        assertEquals(325.6, StockPriceMath.onvistaEurQuote(noXetra)!!, 0.0)
        val other = json("""{"quote":{"last":167.62,"isoCurrency":"EUR","market":{"name":"gettex"}}}""")
        assertEquals(167.62, StockPriceMath.onvistaEurQuote(other)!!, 0.0)
        assertNull(StockPriceMath.onvistaEurQuote(json("""{"quote":$usdHome}""")))
    }

    @Test
    fun aFallbackPriceMustBeNearTheLastKnownOne() {
        assertTrue(StockPriceMath.plausible(110.0, 100.0))
        assertTrue(!StockPriceMath.plausible(130.0, 100.0))
        assertTrue(!StockPriceMath.plausible(70.0, 100.0))
        assertTrue(!StockPriceMath.plausible(100.0, 0.0))
    }

    private fun search(vararg quotes: Triple<String, String, String>): kotlinx.serialization.json.JsonElement =
        Json.parseToJsonElement(
            quotes.joinToString(",", """{"quotes":[""", "]}") { (sym, ex, type) ->
                """{"symbol":"$sym","exchange":"$ex","quoteType":"$type"}"""
            },
        )

    @Test
    fun yahooSymbolForPrefersXetraAndSkipsLookAlikes() {
        val reply = search(
            Triple("WEBNF", "PNK", "EQUITY"),
            Triple("WEBN.MI", "MIL", "ETF"),
            Triple("WEBN.DE", "GER", "ETF"),
            Triple("WEBND.XD", "DXE", "ETF"),
        )
        assertEquals("WEBN.DE", StockPriceMath.yahooSymbolFor(reply, "WEBN"))
    }

    @Test
    fun yahooSymbolForFallsBackToAnotherEurVenueThenAnyListing() {
        assertEquals("WEBN.MI", StockPriceMath.yahooSymbolFor(search(Triple("WEBN.L", "LSE", "ETF"), Triple("WEBN.MI", "MIL", "ETF")), "WEBN"))
        assertEquals("XYZ.L", StockPriceMath.yahooSymbolFor(search(Triple("XYZ.L", "LSE", "ETF")), "XYZ"))
    }

    @Test
    fun yahooSymbolForAnIsinTakesTheInstrumentsListings() {
        // No "<ISIN>.<venue>" listing at all: the venue tickers count.
        assertEquals("XESC.DE", StockPriceMath.yahooSymbolFor(search(Triple("XESC.DE", "GER", "ETF")), "LU0380865021"))
        assertEquals("MEUD.PA", StockPriceMath.yahooSymbolFor(search(Triple("MEUD.PA", "PAR", "ETF")), "LU0908500753"))
        // Xetra beats the Stuttgart fund listing of the same ISIN.
        assertEquals(
            "WEBN.DE",
            StockPriceMath.yahooSymbolFor(
                search(Triple("IE0003XJA0J9.SG", "STU", "MUTUALFUND"), Triple("WEBN.DE", "GER", "ETF")),
                "IE0003XJA0J9",
            ),
        )
        // A traded line (even London's USD one) beats the Stuttgart fund line,
        // which carries no daily closes.
        assertEquals(
            "VWRA.L",
            StockPriceMath.yahooSymbolFor(
                search(Triple("VWRA.L", "LSE", "ETF"), Triple("IE00BK5BQT80.SG", "STU", "MUTUALFUND")),
                "IE00BK5BQT80",
            ),
        )
    }

    @Test
    fun yahooSymbolForFallsBackToAFundLine() {
        assertEquals(
            "IE00BK5BQT80.SG",
            StockPriceMath.yahooSymbolFor(search(Triple("IE00BK5BQT80.SG", "STU", "MUTUALFUND")), "IE00BK5BQT80"),
        )
    }

    @Test
    fun yahooSymbolForIgnoresOtherTypesAndBadReplies() {
        assertNull(StockPriceMath.yahooSymbolFor(search(Triple("WEBNF", "PNK", "EQUITY")), "WEBN"))
        assertNull(StockPriceMath.yahooSymbolFor(search(Triple("WEBN.X", "CCC", "CRYPTOCURRENCY")), "WEBN"))
        assertNull(StockPriceMath.yahooSymbolFor(Json.parseToJsonElement("""{"error":1}"""), "WEBN"))
    }

    @Test
    fun closesBeforeASplitReadAsQuotedThatDay() {
        // NVIDIA's 10:1 split, trimmed from a live reply: the days before it come divided by 10.
        val chart = parse(
            """{"chart":{"result":[{"meta":{"currency":"USD","regularMarketPrice":140.81},
            "timestamp":[1717680600,1717767000,1718026200],
            "events":{"splits":{"1718026200":{"date":1718026200,"numerator":10.0,"denominator":1.0,"splitRatio":"10:1"}}},
            "indicators":{"quote":[{"close":[120.998,120.888,121.79]}]}}],"error":null}}""",
        )!!
        assertEquals(mapOf(1718026200L / 86400 to 10.0), chart.splits)
        assertEquals(listOf(1209.98, 1208.88, 121.79), StockPriceMath.asQuoted(chart.closes, chart.splits).map { (it.second * 100).roundToLong() / 100.0 })
    }

    @Test
    fun aBarBelongsToItsExchangesDay() {
        // As served 2026-12-24: London's rate bars start at 23:00 UTC in summer (Mon 29 June), at 00:00 in winter (Mon 1 Dec).
        fun day(stamp: Long) = parse(
            """{"chart":{"result":[{"meta":{"currency":"EUR","regularMarketPrice":0.88,"exchangeTimezoneName":"Europe/London"},
            "timestamp":[$stamp],"indicators":{"quote":[{"close":[0.8783]}]}}]}}""",
        )!!.closes.single().first
        assertEquals(LocalDate(2026, 6, 29).toEpochDays(), day(1_782_687_600))
        assertEquals(LocalDate(2025, 12, 1).toEpochDays(), day(1_764_547_200))
    }

    @Test
    fun everyListingOfAnIsinIsACandidateTheBestFirst() {
        val reply = search(Triple("IE0003XJA0J9.SG", "STU", "MUTUALFUND"), Triple("WEBN.MI", "MIL", "ETF"), Triple("WEBN.DE", "GER", "ETF"))
        assertEquals(listOf("WEBN.DE", "WEBN.MI", "IE0003XJA0J9.SG"), StockPriceMath.yahooSymbolsFor(reply, "IE0003XJA0J9"))
        assertEquals(emptyList(), StockPriceMath.yahooSymbolsFor(search(), "IE0003XJA0J9"))
    }
}
