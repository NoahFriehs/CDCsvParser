package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import kotlin.math.roundToLong
import kotlinx.datetime.LocalDate
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind
import at.msd.friehs_bicha.cdcsvparser.price.IntradayHistory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChartBenchmarkTest {

    private fun day(s: String) = LocalDate.parse(s).toEpochDays()

    @Test
    fun startsAtThePortfolioValueAndFollowsThePrice() {
        val values = listOf(
            ChartPoint("2026-01", 0.0),      // nothing held yet: no line
            ChartPoint("2026-02", 1000.0),   // the start
            ChartPoint("2026-03", 1500.0),
            ChartPoint("2026-04", 1400.0),   // no benchmark close in April: carried
        )
        val daily = listOf(
            day("2026-01-31") to 40.0,
            day("2026-02-10") to 45.0,
            day("2026-02-28") to 50.0,       // the last close of February counts
            day("2026-03-31") to 60.0,
        )
        val line = ChartBenchmark.line(values, daily, TimeFrame.MONTH)
        assertEquals(listOf(null, 1000.0, 1200.0, 1200.0), line)
        // From the first day something was held; the range's end cuts it.
        val days = listOf(ChartPoint("2026-01-31", 0.0), ChartPoint("2026-02-10", 1000.0), ChartPoint("2026-04-30", 1400.0)) to 0
        assertEquals(60.0 / 45.0 - 1.0, ChartBenchmark.change(days, daily)!!, 1e-12)
        assertEquals(50.0 / 45.0 - 1.0, ChartBenchmark.change(days, daily, end = LocalDate(2026, 2, 28))!!, 1e-12)
        // A later start counts from the close before it.
        assertEquals(60.0 / 50.0 - 1.0, ChartBenchmark.change(days, daily, start = LocalDate(2026, 3, 1))!!, 1e-12)
    }

    @Test
    fun laterPaymentsGoIntoTheBenchmarkToo() {
        // 10 to start, 1000 paid in in February (P/L flat), then the portfolio gains 90.
        val values = listOf(ChartPoint("2026-01", 10.0), ChartPoint("2026-02", 1010.0), ChartPoint("2026-03", 1100.0))
        val pl = listOf(ChartPoint("2026-01", 0.0), ChartPoint("2026-02", 0.0), ChartPoint("2026-03", 90.0))
        val daily = listOf(day("2026-01-31") to 100.0, day("2026-02-28") to 200.0, day("2026-03-31") to 300.0)
        // 0.1 units, + 1000 / 200 = 5.1 units.
        val line = ChartBenchmark.line(values, daily, TimeFrame.MONTH, pl)
        assertEquals(listOf(10.0, 1020.0, 1530.0), line.map { (it!! * 1e6).roundToLong() / 1e6 })
        // The caption names the benchmark's own change, not the payments.
        assertEquals(2.0, ChartBenchmark.change(listOf(ChartPoint("2026-01-31", 10.0)) to 0, daily)!!, 1e-12)
    }

    /** The drawn interval is no input: a year in one bucket still has its change. */
    @Test
    fun aRangeInsideOneBucketHasAChange() {
        val first = LocalDate(2025, 1, 1).toEpochDays()
        val daily = (0L..364L).map { first + it to 100.0 + it }
        val days = daily.map { ChartPoint(LocalDate.fromEpochDays(it.first).toString(), 50.0) } to 0
        assertEquals(3.64, ChartBenchmark.change(days, daily)!!, 1e-12)
        assertEquals(3.64, ChartBenchmark.change(days, daily, LocalDate(2025, 1, 1), LocalDate(2025, 12, 31))!!, 1e-12)
    }

    @Test
    fun noPriceBeforeTheBenchmarkExists() {
        val values = listOf(ChartPoint("2026-01-05", 100.0), ChartPoint("2026-01-06", 110.0), ChartPoint("2026-01-07", 120.0))
        val line = ChartBenchmark.line(values, listOf(day("2026-01-06") to 10.0, day("2026-01-07") to 11.0), TimeFrame.DAY)
        assertEquals(listOf(null, 110.0, 121.0), line.map { it?.let { v -> (v * 1e9).roundToLong() / 1e9 } })
        assertNull(ChartBenchmark.change(values to 0, listOf(day("2026-01-07") to 11.0)))
        assertEquals(List(3) { null }, ChartBenchmark.line(values, emptyList(), TimeFrame.DAY))
    }

    @Test
    fun normalizesTypedSymbols() {
        assertEquals("WEBN.DE", ChartBenchmark.normalize(" webn.de "))
        assertEquals("SOL", ChartBenchmark.normalize("sol"))
        assertNull(ChartBenchmark.normalize("MSCI World"))
        assertNull(ChartBenchmark.normalize(""))
        assertEquals(true, ChartBenchmark.looksLikeStock("^GSPC"))
        assertEquals(false, ChartBenchmark.looksLikeStock("BTC"))
    }

    /** SUI is a coin and a company: the pass holds the coin's candles. */
    @Test
    fun aShareGetsNoCoinsIntradayPrices() {
        val candles = listOf(1_700_000_000L to 3.0)
        val intraday = mapOf("SUI" to IntradayHistory.IntradayData(0, candles))
        assertEquals(candles, benchmarkIntraday("SUI", InstrumentKind.COIN, intraday))
        assertEquals(emptyList(), benchmarkIntraday("SUI", InstrumentKind.STOCK, intraday))
        assertEquals(emptyList(), benchmarkIntraday("IE00B4L5Y983", null, mapOf("IE00B4L5Y983" to IntradayHistory.IntradayData(0, candles))))
    }
}
