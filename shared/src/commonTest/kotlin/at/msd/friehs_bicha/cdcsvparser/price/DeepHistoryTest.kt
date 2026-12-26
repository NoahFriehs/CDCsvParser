package at.msd.friehs_bicha.cdcsvparser.price

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * JVM tests for the deep-history chain: per-source response parsing and
 * pagination cursors (no network), and the chain's ordering / budget
 * semantics. The parse fixtures are real reply shapes captured 2026-10-08.
 */
class DeepHistoryTest {

    private val json = Json { ignoreUnknownKeys = true }
    private fun el(s: String): JsonElement = json.parseToJsonElement(s)

    // ------------------------------------------------ Bitstamp

    @Test
    fun `bitstamp page parses days and closes from string fields`() {
        val page = BitstampHistorySource.parsePage(
            el(
                "{\"data\":{\"pair\":\"BTC/EUR\",\"ohlc\":[" +
                    "{\"timestamp\":\"1609459200\",\"open\":\"11000\",\"high\":\"11400\"," +
                    "\"low\":\"10900\",\"close\":\"11234.56\",\"volume\":\"1.2\"}," +
                    "{\"timestamp\":\"1609545600\",\"open\":\"11234.56\",\"high\":\"12000\"," +
                    "\"low\":\"11100\",\"close\":\"11987.01\",\"volume\":\"2.3\"}" +
                    "]}}"
            )
        )
        assertEquals(
            listOf((1609459200L / 86_400L) to 11234.56, (1609545600L / 86_400L) to 11987.01),
            page,
        )
    }

    @Test
    fun `bitstamp page rejects malformed and unsigned shapes`() {
        assertNull(BitstampHistorySource.parsePage(el("{\"code\":\"validation-error\"}")))
        assertNull(BitstampHistorySource.parsePage(el("{\"data\":{\"ohlc\":[]}}")))
        assertNull(
            BitstampHistorySource.parsePage(
                el("{\"data\":{\"ohlc\":[{\"timestamp\":\"1609459200\",\"close\":\"-5\"}]}}")
            )
        )
    }

    @Test
    fun `bitstamp drops candles without volume`() {
        val page = BitstampHistorySource.parsePage(
            el(
                "{\"data\":{\"ohlc\":[" +
                    "{\"timestamp\":\"1609459200\",\"close\":\"11234.56\",\"volume\":\"1.2\"}," +
                    "{\"timestamp\":\"1609545600\",\"close\":\"11234.56\",\"volume\":\"0.00000000\"}" +
                    "]}}"
            )
        )
        assertEquals(listOf((1609459200L / 86_400L) to 11234.56), page)
    }

    // ------------------------------------------------ Kraken

    @Test
    fun `kraken page parses close at index 4 with full precision`() {
        val page = KrakenHistorySource.parsePage(
            el(
                "{\"error\":[],\"result\":{\"XXBTZEUR\":[" +
                    "[1609459200, 11000.0, 11400.0, 10900.0, 11234.5678, 11100.0, 1.5, 70]," +
                    "[1609545600, 11234.5678, 12000.0, 11100.0, 11987.0123, 11600.0, 2.5, 90]" +
                    "],\"last\":1609545600}}"
            )
        )
        assertEquals(
            listOf((1609459200L / 86_400L) to 11234.5678, (1609545600L / 86_400L) to 11987.0123),
            page,
        )
    }

    @Test
    fun `kraken pair map covers the 14 EUR pairs and nothing else`() {
        assertEquals("XXBTZEUR", KrakenHistorySource.EUR_PAIRS["BTC"])
        assertEquals("XETHZEUR", KrakenHistorySource.EUR_PAIRS["ETH"])
        assertEquals(15, KrakenHistorySource.EUR_PAIRS.size)   // exactly the 15 EUR pair keys
        assertNull(KrakenHistorySource.EUR_PAIRS["DOGE"])
        assertNull(KrakenHistorySource.EUR_PAIRS["SOL"])
    }

    @Test
    fun `kraken page rejects error replies`() {
        assertNull(
            KrakenHistorySource.parsePage(el("{\"error\":[\"EQuery:Unknown asset pair\"],\"result\":{}}"))
        )
    }

    // ------------------------------------------------ CryptoCompare

    @Test
    fun `cc page parses close and day from the Data array`() {
        val page = CryptoCompareHistorySource.parsePage(
            el(
                "{\"Data\":[" +
                    "{\"UNIT\":\"DAY\",\"TIMESTAMP\":1609459200,\"TYPE\":\"986\",\"MARKET\":\"cadli\"," +
                    "\"INSTRUMENT\":\"BTC-EUR\",\"OPEN\":11000,\"HIGH\":11400,\"LOW\":10900," +
                    "\"CLOSE\":11234.56,\"VOLUME\":1.2,\"QUOTE_VOLUME\":13000}," +
                    "{\"UNIT\":\"DAY\",\"TIMESTAMP\":1609545600,\"TYPE\":\"986\",\"MARKET\":\"cadli\"," +
                    "\"INSTRUMENT\":\"BTC-EUR\",\"OPEN\":11234.56,\"HIGH\":12000,\"LOW\":11100," +
                    "\"CLOSE\":11987.01,\"VOLUME\":2.2,\"QUOTE_VOLUME\":24000}" +
                    "]}"
            )
        )
        assertEquals(
            listOf((1609459200L / 86_400L) to 11234.56, (1609545600L / 86_400L) to 11987.01),
            page,
        )
    }

    @Test
    fun `cc page drops zero closes and days without volume`() {
        val page = CryptoCompareHistorySource.parsePage(
            el(
                "{\"Data\":[" +
                    "{\"TIMESTAMP\":1609372800,\"CLOSE\":11000.5,\"VOLUME\":0}," +
                    "{\"TIMESTAMP\":1609459200,\"CLOSE\":0,\"VOLUME\":3.1}," +
                    "{\"TIMESTAMP\":1609545600,\"CLOSE\":11987.01,\"VOLUME\":2.2}" +
                    "]}"
            )
        )
        assertEquals(listOf((1609545600L / 86_400L) to 11987.01), page)
    }

    @Test
    fun `cc page rejects error replies`() {
        assertNull(CryptoCompareHistorySource.parsePage(el("{\"Data\":[],\"Err\":{\"type\":99,\"message\":\"x\"}}")))
        assertNull(CryptoCompareHistorySource.parsePage(el("{\"Response\":\"Error\"}")))
    }

    // ------------------------------------------------ chain semantics

    @Test
    fun goldInGramsIsFetchedAsAnOunceOfPaxGoldAndScaled() {
        val asked = ArrayList<String>()
        val source = FakeSource("Kraken") { symbol, _, toDay ->
            asked.add(symbol)
            if (symbol == "PAXG") listOf(toDay - 1 to 3110.34768, toDay to 3421.38) else null
        }
        val (series, name) = DeepHistoryChain(listOf(source)).fetch("XAU", 0, 20_000)!!
        assertEquals(listOf("PAXG"), asked)
        assertEquals("Kraken", name)
        assertEquals(100.0, series[0].second, 1e-9)            // 3110.35 EUR/oz = 100 EUR/g
        assertEquals(110.0, series[1].second, 1e-3)
    }

    @Test
    fun `a renamed coin's days before the rename come from its old ticker - crash included`() {
        val renamed = LocalDate(2022, 5, 28).toEpochDays()
        val relisted = renamed + 2
        val halted = renamed - 15
        val today = renamed + 200
        val asked = ArrayList<String>()
        val source = FakeSource("Binance") { symbol, from, to ->
            asked.add("$symbol $from..$to")
            when (symbol) {
                // The old coin: ~80 EUR, then the collapse to ~0.0001 before the halt.
                "LUNA" -> (from..minOf(to, halted)).map { it to if (it < halted - 5) 80.0 else 0.0001 }
                "LUNC" -> (maxOf(from, relisted)..to).map { it to 0.0001 }
                else -> null
            }
        }
        val (series, name) = DeepHistoryChain(listOf(source)).fetch("LUNC", renamed - 90, today)!!

        assertEquals(renamed - 90, series.first().first)
        assertEquals(80.0, series.first().second, 0.0)
        assertTrue(series.none { it.first in (halted + 1) until relisted })
        assertEquals(today, series.last().first)
        assertEquals(listOf("LUNC ${renamed - 90}..$today", "LUNA ${renamed - 90}..${renamed - 1}"), asked)
        assertTrue(name.contains("LUNA"), name)
    }

    @Test
    fun `a window after the rename never asks the old ticker`() {
        val renamed = LocalDate(2022, 5, 28).toEpochDays()
        val asked = ArrayList<String>()
        val source = FakeSource("Binance") { symbol, from, to ->
            asked.add(symbol)
            if (symbol == "LUNC") (from..to).map { it to 0.0001 } else null
        }
        DeepHistoryChain(listOf(source)).fetch("LUNC", renamed + 10, renamed + 100)
        assertEquals(listOf("LUNC"), asked)
    }

    private class FakeSource(
        override val name: String,
        private val exhaustOnCall: Boolean = false,
        private val answer: (String, Long, Long) -> List<Pair<Long, Double>>?,
    ) : DeepHistorySource {
        override var passExhausted = false
        var calls = 0
        override fun onPassStart() {
            calls = 0
        }

        override fun dailyEur(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>? {
            if (exhaustOnCall && calls == 0) passExhausted = true
            calls++
            return answer(symbol, fromDay, toDay)
        }
    }

    private fun seriesTo(toDay: Long, days: Int) =
        List(days) { (toDay - days + 1 + it) to (100.0 + it) }

    @Test
    fun `chain walks to the first source reaching the present`() {
        val a = FakeSource("A") { _, _, toDay -> seriesTo(toDay, 3).dropLast(5) }   // ends well before today → rejected
        val b = FakeSource("B") { _, fromDay, toDay -> seriesTo(toDay, (toDay - fromDay + 1).toInt()) }
        val c = FakeSource("C") { _, fromDay, toDay -> seriesTo(toDay, (toDay - fromDay + 1).toInt()) }
        val chain = DeepHistoryChain(listOf(a, b, c))
        val result = chain.fetch("X", fromDay = 10, toDay = 20)
        assertEquals("B", result?.second)   // C must not even be tried
        assertEquals(0, c.calls)
        assertEquals(11, result?.first?.size)
    }

    @Test
    fun `a late-listed winner gets its older days from a later source that agrees`() {
        fun byDay(from: Long, to: Long) = (from..to).map { it to 100.0 + it * 0.01 }
        val bitstamp = FakeSource("Bitstamp") { _, _, toDay -> byDay(toDay - 366, toDay) }
        val binance = FakeSource("Binance") { _, fromDay, toDay -> byDay(fromDay, toDay).map { (d, p) -> d to p * 1.01 } }
        val (series, name) = DeepHistoryChain(listOf(bitstamp, binance)).fetch("BNB", 1000, 3390)!!
        assertEquals("Bitstamp+Binance", name)
        assertEquals(1000L, series.first().first)
        assertEquals(2391, series.size)
        assertEquals(100.0 + (3390 - 366) * 0.01, series.first { it.first == 3390L - 366 }.second, 1e-9)   // the winner's own days stay
    }

    @Test
    fun `an older part that disagrees with the winner is not stitched`() {
        val bitstamp = FakeSource("Bitstamp") { _, _, toDay -> seriesTo(toDay, 367) }
        val namesake = FakeSource("Binance") { _, fromDay, toDay ->
            seriesTo(toDay, (toDay - fromDay + 1).toInt()).map { (d, p) -> d to p * 3 }
        }
        val (series, name) = DeepHistoryChain(listOf(bitstamp, namesake)).fetch("BNB", 1000, 3390)!!
        assertEquals("Bitstamp", name)
        assertEquals(367, series.size)
    }

    @Test
    fun `older part without shared days must meet the winner closely`() {
        val winner = (100L..200L).map { it to 10.0 }
        assertEquals(10, olderPart(winner, (90L..99L).map { it to 9.0 })?.size)
        assertNull(olderPart(winner, (50L..60L).map { it to 10.0 }))        // a gap of 39 days
        assertNull(olderPart(winner, (90L..99L).map { it to 2.0 }))         // another price level
        assertNull(olderPart(winner, (150L..200L).map { it to 10.0 }))      // nothing older
    }

    @Test
    fun `a reused ticker keeps only the coin after the level shift`() {
        // Binance LUNAUSDT: Terra Classic at ~0.0001, then Terra 2.0 at ~5.
        val classic = (0L..29L).map { it to 0.0001 * (1 + it % 3) }
        val terra2 = (30L..59L).map { it to 5.0 + (it % 4) * 0.1 }
        assertEquals(terra2, sinceLastLevelShift(classic + terra2))
    }

    @Test
    fun `a crash and a halt and a relisting keep only the relisted coin`() {
        // Binance LUNAUSDT 2022: 80 -> 0.0001 within a week, no candles for
        // two weeks, then Terra 2.0 at ~6.
        val calm = (0L..19L).map { it to 80.0 }
        val crash = listOf(20L to 60.0, 21L to 30.0, 22L to 1.0, 23L to 0.1, 24L to 0.001, 25L to 0.0001)
        val relisted = (40L..59L).map { it to 6.0 }
        assertEquals(relisted, sinceLastLevelShift(calm + crash + relisted))
        // A halt that resumes at the old level is the same coin.
        val resumed = (40L..59L).map { it to 80.0 }
        assertEquals(calm + resumed, sinceLastLevelShift(calm + resumed))
    }

    @Test
    fun `a single wild tick or a steady crash is no level shift`() {
        val flat = (0L..59L).map { it to 10.0 }
        val tick = flat.map { (d, p) -> d to if (d == 30L) p * 50 else p }
        assertEquals(tick, sinceLastLevelShift(tick))
        val crash = (0L..59L).map { it to 100.0 * 0.8.pow(it.toDouble()) }   // -20 % a day
        assertEquals(crash, sinceLastLevelShift(crash))
        assertEquals(flat.take(5), sinceLastLevelShift(flat.take(5)))
    }

    @Test
    fun `exhausted source is skipped for the rest of the pass`() {
        val a = FakeSource("A", exhaustOnCall = true) { _, fromDay, toDay -> null }
        val b = FakeSource("B") { _, fromDay, toDay -> seriesTo(toDay, (toDay - fromDay + 1).toInt()) }
        val chain = DeepHistoryChain(listOf(a, b))
        assertEquals("B", chain.fetch("X", 1, 5)?.second)
        assertEquals(1, a.calls)   // a called once, then stayed out
        assertEquals("B", chain.fetch("Y", 1, 5)?.second)
        assertTrue(a.calls <= 1)
        assertFalse(a.passExhausted.not())
    }

    @Test
    fun `no series at all gives null`() {
        val a = FakeSource("A") { _, _, _ -> null }
        val b = FakeSource("B") { _, _, _ -> emptyList() }
        assertNull(DeepHistoryChain(listOf(a, b)).fetch("X", 0, 1000))
    }

    @Test
    fun `a delisted coin's past is the fallback - never the winner`() {
        val pastA = FakeSource("A") { _, _, _ -> seriesTo(5, 3) }     // ends at day 5, today is 1000
        val pastB = FakeSource("B") { _, _, _ -> seriesTo(600, 500) } // longer, still ends in the past
        val (series, name) = DeepHistoryChain(listOf(pastA, pastB)).fetch("X", 0, 1000)!!
        assertEquals("B", name)
        assertEquals(600L, series.last().first)
        val live = FakeSource("C") { _, fromDay, toDay -> seriesTo(toDay, (toDay - fromDay + 1).toInt()) }
        assertEquals("C", DeepHistoryChain(listOf(pastB, live)).fetch("X", 0, 1000)?.second)
    }

    @Test
    fun `blocklisted ambiguous tickers are skipped without touching any source`() {
        val a = FakeSource("A") { _, fromDay, toDay -> seriesTo(toDay, (toDay - fromDay + 1).toInt()) }
        val chain = DeepHistoryChain(listOf(a))
        // BOOST is in CryptoPricesCryptoCompare.NO_LIVE_PRICE_SYMBOLS (the
        // 2026-10-08 incident: a deep fsym=BOOST fetch priced 471 M tokens
        // at a same-named different coin, a 764 kEUR phantom position).
        assertNull(chain.fetch("BOOST", 0, 1000))
        assertEquals(0, a.calls)   // no source may even see it
    }

    @Test
    fun `GODL is blocklisted - the only CoinGecko GODL is a pricier namesake`() {
        val a = FakeSource("A") { _, fromDay, toDay -> seriesTo(toDay, (toDay - fromDay + 1).toInt()) }
        val chain = DeepHistoryChain(listOf(a))
        assertNull(chain.fetch("godl", 0, 1000))
        assertEquals(0, a.calls)
    }

    @Test
    fun `consistentWith rejects a same-ticker different coin on settled days`() {
        // old cache: 300 settled days @ 0.059 (the final closes)
        val old = (0L..299L).toList().reversed().map { d -> d to 0.059 }
        // fresh deep source: 22x on every other overlapping day (the wrong coin)
        val fresh = (50L..399L).map { day -> day to (if (day % 2L == 0L) 1.33 else 0.059) }
        assertFalse(PriceHistoryProvider.consistentWith(old, fresh))
    }

    @Test
    fun `consistentWith accepts same data and tiny real moves and sparse overlap`() {
        val base = (0L..399L).map { d -> d to (1.0 + (d % 7L) * 0.01) }
        assertTrue(PriceHistoryProvider.consistentWith(base, base))
        // a 1-day 3x jump in 400 days (e.g. rebase/split recorded once): fine
        val rebased = base.map { (day, p) -> day to (if (day == 200L) p * 3.0 else p) }
        assertTrue(PriceHistoryProvider.consistentWith(base.take(300), rebased))
        // fewer than 30 shared days: nothing to contradict yet
        val disjoint = (0L..9L).map { d -> d to 1.0 }
        val far      = (100L..2000L).map { d -> d to 99.0 }
        assertTrue(PriceHistoryProvider.consistentWith(disjoint, far))
    }

    @Test
    fun `beginPass resets the per-pass counters of sources`() {
        val a = FakeSource("A") { _, fromDay, toDay -> seriesTo(toDay, (toDay - fromDay + 1).toInt()) }
        val chain = DeepHistoryChain(listOf(a))
        chain.fetch("X", 0, 5)
        assertEquals(1, a.calls)
        chain.beginPass()
        assertEquals(0, a.calls)
    }

    // ------------------------------------------------ shared helpers

    @Test
    fun `kraken intraday candles keep their epoch second`() {
        val json = el(
            "{\"error\":[],\"result\":{\"XXBTZEUR\":[" +
                "[1609459200, 1, 1, 1, 11234.5, 1, 1, 1],[1609461000, 1, 1, 1, 0, 1, 1, 1],[1609462800, 1, 1, 1, \"11300.25\", 1, 1, 1]" +
                "],\"last\":1609462800}}"
        )
        assertEquals(
            listOf(1609459200L to 11234.5, 1609462800L to 11300.25),
            KrakenHistorySource.parsePage(json, perDay = false),
        )
    }

    @Test
    fun `trim window keeps the days inside ascending`() {
        val byDay = hashMapOf(5L to 5.0, 1L to 1.0, 3L to 3.0, 9L to 9.0)
        assertEquals(listOf(3L to 3.0, 5L to 5.0), trimWindow(2, 6, byDay))
        assertNull(trimWindow(10, 20, byDay))
    }

    @Test
    fun `call spacer waits between calls`() {
        val spacer = CallSpacer(60)
        // Before the first call: a pause of the host in between must not shorten what is measured.
        val start = TimeSource.Monotonic.markNow()
        spacer.space()
        spacer.space()
        assertTrue(start.elapsedNow() >= 50.milliseconds)
    }

    @Test
    fun `a coin whose ticker was renamed reads its present under the new one`() {
        val day = LocalDate(2024, 9, 13).toEpochDays()
        val today = day + 400
        val source = FakeSource("Binance") { symbol, from, to ->
            when (symbol) {
                "MATIC" -> (from..minOf(to, day - 3)).map { it to 0.34 }.ifEmpty { null }
                "POL" -> (maxOf(from, day)..to).map { it to 0.35 }
                else -> null
            }
        }
        for (held in listOf("MATIC", "POL")) {
            val (series, _) = DeepHistoryChain(listOf(source)).fetch(held, day - 50, today)!!
            assertEquals(day - 50, series.first().first, held)
            assertEquals(today, series.last().first, held)
            assertEquals(0.35, series.first { it.first == day }.second, 0.0, held)
            assertEquals(0.34, series.first { it.first == day - 3 }.second, 0.0, held)
        }
    }

    @Test
    fun `a same-named coin on an exchange is passed over`() {
        val other = FakeSource("Binance") { _, _, toDay -> seriesTo(toDay, 5).map { (d, _) -> d to 0.037 } }
        val right = FakeSource("Crypto.com") { _, _, toDay -> seriesTo(toDay, 5).map { (d, _) -> d to 0.00008 } }
        val far = { _: String, close: Double -> close > 0.001 }
        assertEquals("Crypto.com", DeepHistoryChain(listOf(other, right), isOther = far).fetch("NIGHT", 10, 20)?.second)
        assertNull(DeepHistoryChain(listOf(other), isOther = far).fetch("NIGHT", 10, 20))
    }

    @Test
    fun `a coin verified by hand keeps its past over a long gap`() {
        val winner = FakeSource("Kraken") { _, _, toDay -> (toDay - 720..toDay).map { it to 190.0 } }
        val past = FakeSource("Binance") { _, from, toDay -> (from..toDay - 1040).map { it to 110.0 } }
        val (series, _) = DeepHistoryChain(listOf(winner, past)).fetch("XMR", 1000, 3000)!!
        assertEquals(1000L, series.first().first)
        // Not for a ticker nobody checked.
        assertEquals(3000L - 720, DeepHistoryChain(listOf(winner, past)).fetch("QQQ", 1000, 3000)!!.first.first().first)
    }
}
