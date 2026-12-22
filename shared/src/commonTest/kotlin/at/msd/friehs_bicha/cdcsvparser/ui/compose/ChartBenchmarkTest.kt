package at.msd.friehs_bicha.cdcsvparser.ui.compose

import kotlin.math.roundToLong
import kotlinx.datetime.LocalDate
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
        assertEquals(0.2, ChartBenchmark.change(line)!!, 1e-12)
    }

    @Test
    fun noPriceBeforeTheBenchmarkExists() {
        val values = listOf(ChartPoint("2026-01-05", 100.0), ChartPoint("2026-01-06", 110.0), ChartPoint("2026-01-07", 120.0))
        val line = ChartBenchmark.line(values, listOf(day("2026-01-06") to 10.0, day("2026-01-07") to 11.0), TimeFrame.DAY)
        assertEquals(listOf(null, 110.0, 121.0), line.map { it?.let { v -> (v * 1e9).roundToLong() / 1e9 } })
        assertNull(ChartBenchmark.change(listOf(null, 5.0)))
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
}
