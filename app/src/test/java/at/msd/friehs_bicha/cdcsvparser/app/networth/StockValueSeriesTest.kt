package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.app.StockHoldingLine
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ChartPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StockValueSeriesTest {

    private val today = LocalDate.parse("2026-11-22")
    private fun day(s: String) = LocalDate.parse(s).toEpochDay()

    @Test
    fun valuesEachDayAtTheCloseValidThenAndPinsTodayLive() {
        val h = StockHoldingLine.parse("S;s1;AAPL;-;2;-;2026-11-19")!!
        val history = mapOf("AAPL" to listOf(day("2026-11-18") to 100.0, day("2026-11-20") to 110.0))
        val points = StockValueSeries.build(listOf(h), history, mapOf("AAPL" to 120.0), today)
        assertEquals(
            listOf(
                ChartPoint("2026-11-19", 200.0),   // the 11-18 close carried
                ChartPoint("2026-11-20", 220.0),
                ChartPoint("2026-11-21", 220.0),   // a weekend: the last close holds
                ChartPoint("2026-11-22", 240.0),   // live
            ),
            points,
        )
    }

    @Test
    fun aHoldingWithoutSinceStartsAtItsFirstCloseAndLaterOnesJoin() {
        val a = StockHoldingLine.parse("S;a;AAPL;-;1;-;-")!!
        val b = StockHoldingLine.parse("S;b;SAP.DE;-;1;-;2026-11-22")!!
        val history = mapOf(
            "AAPL" to listOf(day("2026-11-21") to 100.0),
            "SAP.DE" to listOf(day("2026-11-01") to 50.0),
        )
        val points = StockValueSeries.build(listOf(a, b), history, emptyMap(), today)
        assertEquals(listOf(ChartPoint("2026-11-21", 100.0), ChartPoint("2026-11-22", 150.0)), points)
    }

    @Test
    fun anUndatedHoldingIsPlottedOverTheLastYearAtMost() {
        val h = StockHoldingLine.parse("S;s1;AAPL;-;1;-;-")!!
        val history = mapOf("AAPL" to listOf(day("1980-12-12") to 0.1))
        val points = StockValueSeries.build(listOf(h), history, emptyMap(), today)
        assertEquals(StockValueSeries.UNDATED_DAYS + 1, points.size.toLong())
        assertEquals(today.minusDays(StockValueSeries.UNDATED_DAYS).toString(), points.first().key)
    }

    @Test
    fun unpricedHoldingsAreLeftOut() {
        val h = StockHoldingLine.parse("S;s1;NOPE;-;1;-;-")!!
        assertTrue(StockValueSeries.build(listOf(h), emptyMap(), emptyMap(), today).isEmpty())
        val future = StockHoldingLine.parse("S;s2;AAPL;-;1;-;2027-01-01")!!
        assertTrue(StockValueSeries.build(listOf(future), emptyMap(), mapOf("AAPL" to 1.0), today).isEmpty())
    }
}
