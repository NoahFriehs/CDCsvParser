package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The Binance and Crypto.com deep sources against fakes shaped like the
 * live replies (probed 2026-12-17): Binance pages forward 1000 days from
 * `startTime`; Crypto.com answers the newest 300 days of a range.
 */
class BinanceCryptoComHistoryTest {

    private val dayMs = DAY_SECONDS * 1000
    private val today = PriceHistoryProvider.todayUtcDay()
    private val json = Json { ignoreUnknownKeys = true }

    /** pair → (first day, price on a day); a fake `klines` paging forward 1000 days. */
    private fun binance(pairs: Map<String, Pair<Long, (Long) -> Double>>, calls: MutableList<String> = ArrayList()) =
        BinanceHistorySource(fetchPage = { pair, startMs, endMs ->
            calls.add(pair)
            val (listed, price) = pairs[pair] ?: return@BinanceHistorySource null
            (maxOf(startMs / dayMs, listed)..minOf(endMs / dayMs, today)).take(1000).map { Candle(it, price(it)) }
        })

    private val eurUsdt = "EURUSDT" to (0L to { _: Long -> 1.25 })

    @Test
    fun `a EUR pair answers as it is`() {
        val src = binance(mapOf("BNBEUR" to (0L to { d: Long -> 400.0 + d % 3 }), eurUsdt))
        val series = src.dailyEur("BNB", today - 2390, today)!!
        assertEquals(2391, series.size)
        assertEquals(400.0 + (today - 2390) % 3, series.first().second, 1e-9)
    }

    @Test
    fun `a USDT pair is converted with the day's EURUSDT close`() {
        val src = binance(mapOf("FUNUSDT" to (0L to { _: Long -> 0.015 }), eurUsdt))
        val series = src.dailyEur("FUN", today - 1500, today)!!
        assertEquals(1501, series.size)
        assertEquals(0.012, series.first().second, 1e-12)
    }

    @Test
    fun `days before the EUR pair opened come from the USDT pair`() {
        val opened = today - 300
        val src = binance(
            mapOf(
                "BNBEUR" to (opened to { _: Long -> 500.0 }),
                "BNBUSDT" to (0L to { _: Long -> 600.0 }),
                eurUsdt,
            ),
        )
        val series = src.dailyEur("BNB", today - 1000, today)!!
        assertEquals(1001, series.size)
        assertEquals(480.0, series.first().second, 1e-9)                       // 600 USDT / 1.25
        assertEquals(500.0, series.first { it.first == opened }.second, 1e-9)  // the EUR pair wins
    }

    @Test
    fun `USDT itself is the inverse of EURUSDT`() {
        val series = binance(mapOf(eurUsdt)).dailyEur("USDT", today - 10, today)!!
        assertEquals(11, series.size)
        assertEquals(0.8, series.last().second, 1e-12)
    }

    @Test
    fun `an unknown coin is not served`() {
        assertNull(binance(mapOf(eurUsdt)).dailyEur("CUDOS", today - 10, today))
        assertNull(binance(mapOf(eurUsdt)).dailyEur("A/B", today - 10, today))
    }

    @Test
    fun `binance klines parse open day and close`() {
        val page = BinanceHistorySource.parsePage(
            json.parseToJsonElement(
                "[[1640995200000,\"449.7\",\"465.1\",\"449.6\",\"464.8\",\"7907.8\",1641081599999]," +
                    "[1641081600000,\"464.8\",\"470\",\"460\",\"0\",\"1\",1]]"
            )
        )
        assertEquals(listOf(18993L to 464.8), page)
        assertNull(BinanceHistorySource.parsePage(json.parseToJsonElement("{\"code\":-1121,\"msg\":\"Invalid symbol.\"}")))
    }

    @Test
    fun `crypto com pages back 300 days at a time and converts USD`() {
        var calls = 0
        val src = CryptoComHistorySource(
            eurPerUsd = { from, to -> (from..to).map { it to 0.9 } },
            fetchPage = { instrument, startMs, endMs ->
                calls++
                if (instrument != "CRO_USD") return@CryptoComHistorySource emptyList()
                (maxOf(startMs / dayMs, today - 2000)..minOf(endMs / dayMs, today)).toList().takeLast(300)
                    .map { Candle(it, 0.1) }
            },
        )
        val series = src.dailyEur("CRO", today - 1500, today)!!
        assertEquals(1501, series.size)
        assertEquals(0.09, series.first().second, 1e-12)
        assertEquals(6, calls)
        assertNull(src.dailyEur("CUDOS", today - 10, today))
    }

    @Test
    fun `crypto com reply parses and rejects an error code`() {
        val ok = json.parseToJsonElement(
            "{\"code\":0,\"result\":{\"data\":[{\"o\":\"1\",\"c\":\"0.0778\",\"t\":1771632000000}]}}"
        )
        assertEquals(listOf(20505L to 0.0778), CryptoComHistorySource.parsePage(ok))
        assertNull(CryptoComHistorySource.parsePage(json.parseToJsonElement("{\"code\":10004}")))
    }

    @Test
    fun `candles without volume are no price`() {
        // CUDOS_USD after the 2024-09-30 migration: the last close repeated at volume 0.
        val cdc = json.parseToJsonElement(
            "{\"code\":0,\"result\":{\"data\":[" +
                "{\"c\":\"0.0106233\",\"v\":\"5440\",\"t\":1727654400000}," +
                "{\"c\":\"0.0106233\",\"v\":\"0\",\"t\":1727740800000}]}}"
        )
        assertEquals(listOf(19996L to 0.0106233), CryptoComHistorySource.parsePage(cdc))
        val binance = json.parseToJsonElement(
            "[[1640995200000,\"1\",\"1\",\"1\",\"1.0000\",\"398714296.0\",1]," +
                "[1641081600000,\"1\",\"1\",\"1\",\"1.0000\",\"0.00000000\",1]]"
        )
        assertEquals(listOf(18993L to 1.0), BinanceHistorySource.parsePage(binance))
    }

    @Test
    fun `a dead pair's untraded pages still page back to its traded past`() {
        // CUDOS_USD: traded until 500 days ago, then its last close at volume 0.
        val src = CryptoComHistorySource(
            eurPerUsd = { from, to -> (from..to).map { it to 0.9 } },
            fetchPage = { _, startMs, endMs ->
                (maxOf(startMs / dayMs, today - 1200)..minOf(endMs / dayMs, today)).toList().takeLast(300)
                    .map { Candle(it, if (it <= today - 500) 0.005 else 0.0106233, traded = it <= today - 500) }
            },
        )
        val series = src.dailyEur("CUDOS", today - 1000, today)!!
        assertEquals(today - 1000, series.first().first)
        assertEquals(today - 500, series.last().first)
        assertEquals(0.0045, series.last().second, 1e-12)
    }

    /** Like [binance], but call number [failing] of [failingPair] gets no answer. */
    private fun failingOnce(pairs: Map<String, Pair<Long, (Long) -> Double>>, failingPair: String, failing: Int): BinanceHistorySource {
        var seen = 0
        return BinanceHistorySource(fetchPage = { pair, startMs, endMs ->
            if (pair == failingPair && ++seen == failing) return@BinanceHistorySource null
            val (listed, price) = pairs[pair] ?: return@BinanceHistorySource null
            (maxOf(startMs / dayMs, listed)..minOf(endMs / dayMs, today)).take(1000).map { Candle(it, price(it)) }
        })
    }

    @Test
    fun `a failed later page is no complete series`() {
        val src = failingOnce(mapOf("FUNUSDT" to (0L to { _: Long -> 0.015 }), eurUsdt), "FUNUSDT", 2)
        assertNull(src.dailyEur("FUN", today - 1800, today))
        assertEquals(1801, src.dailyEur("FUN", today - 1800, today)!!.size)
    }

    @Test
    fun `a failed later page of the rate is asked again`() {
        val src = failingOnce(mapOf("FUNUSDT" to (0L to { _: Long -> 0.015 }), eurUsdt), "EURUSDT", 2)
        assertNull(src.dailyEur("FUN", today - 1800, today))
        assertEquals(1801, src.dailyEur("FUN", today - 1800, today)!!.size)
    }

    @Test
    fun `days before EURUSDT opened are converted with the stored USD rate`() {
        // ADAUSDT trades since 2018, EURUSDT since 2020; the bank rate has no weekend days.
        val opened = today - 100
        val stored = (today - 1000..today).filter { it % 7 < 5 }.map { it to 0.9 }
        var asked = 0
        val src = BinanceHistorySource(
            usdRates = { asked++; stored },
            fetchPage = { pair, startMs, endMs ->
                val (listed, price) = when (pair) {
                    "ADAUSDT" -> 0L to 0.5
                    "EURUSDT" -> opened to 1.25
                    else -> return@BinanceHistorySource null
                }
                (maxOf(startMs / dayMs, listed)..minOf(endMs / dayMs, today)).take(1000).map { Candle(it, price) }
            },
        )
        val series = src.dailyEur("ADA", today - 400, today)!!.toMap()
        assertEquals(401, series.size)
        assertEquals(0.45, series.getValue(today - 400), 1e-12)
        assertEquals(0.4, series.getValue(opened), 1e-12)   // the coin market's own rate wins
        src.dailyEur("ADA", today - 400, today)
        assertEquals(1, asked)
    }

    @Test
    fun `a blocked Binance leaves the Crypto com coins their stored USD rate`() {
        val binance = BinanceHistorySource(usdRates = { (today - 50..today).map { it to 0.9 } }, fetchPage = { _, _, _ -> null })
        val cro = CryptoComHistorySource(
            eurPerUsd = binance::eurPerUsd,
            fetchPage = { _, startMs, endMs -> (startMs / dayMs..minOf(endMs / dayMs, today)).toList().takeLast(300).map { Candle(it, 0.1) } },
        )
        val series = cro.dailyEur("CRO", today - 10, today)!!
        assertEquals(11, series.size)
        assertEquals(0.09, series.last().second, 1e-12)
    }

    @Test
    fun `no stored rate is asked for while EURUSDT covers the window`() {
        val src = BinanceHistorySource(
            usdRates = { error("not needed") },
            fetchPage = { _, startMs, endMs -> (startMs / dayMs..minOf(endMs / dayMs, today)).take(1000).map { Candle(it, 1.25) } },
        )
        assertEquals(11, src.dailyEur("USDT", today - 10, today)!!.size)
    }
}
