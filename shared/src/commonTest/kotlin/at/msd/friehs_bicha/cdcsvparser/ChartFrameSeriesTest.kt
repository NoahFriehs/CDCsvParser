package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.DailyPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.HistoricalSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.aggregateFrameSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.walletFrameLine
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChartFrameSeriesTest {

    private val d1 = LocalDate(2026, 1, 1)
    private val d2 = d1.plusDays(1)
    private val d3 = d1.plusDays(2)
    private val spent = listOf(DailyPoint(d1, 10.0), DailyPoint(d2, 20.0), DailyPoint(d3, 30.0))
    private fun pts(vararg v: Pair<LocalDate, Double>) = v.map { ChartPoint(it.first.toString(), it.second) }
    private val historical = HistoricalSeries(
        value = pts(d1 to 100.0, d2 to 110.0, d3 to 120.0),
        pl = pts(d1 to 0.0, d2 to 5.0, d3 to 10.0),
        bonus = pts(d1 to 0.0, d2 to 1.0, d3 to 1.0),
        estimatedCount = 2,
    )

    private fun daily(rangeStart: LocalDate?, cumulative: Boolean) = aggregateFrameSeries(
        timeFrame = TimeFrame.DAY,
        aggregateInvested = spent,
        historical = historical,
        intradayStock = null,
        subSpentRows = null,
        window = null,
        nowTsSec = 0L,
        rangeStart = rangeStart,
        rangeEnd = null,
        spentCumulative = cumulative,
    )

    @Test
    fun `a part whose own spent is still loading draws no spent and no P L`() {
        val m = aggregateFrameSeries(
            timeFrame = TimeFrame.DAY,
            aggregateInvested = emptyList(),
            historical = historical,
            intradayStock = null,
            subSpentRows = null,
            window = null,
            nowTsSec = 0L,
            rangeStart = null,
            rangeEnd = null,
            spentCumulative = false,
            spentKnown = false,
        )
        assertEquals(setOf(ChartSeries.VALUE, ChartSeries.BONUS), m.keys)
    }

    @Test
    fun `daily frame ranges the spent flow`() {
        val m = daily(rangeStart = d2, cumulative = false)
        assertEquals(pts(d2 to 20.0, d3 to 30.0) to 0, m[ChartSeries.INVESTED])
    }

    @Test
    fun `daily cumulative spent carries the pre-range total into the first bucket`() {
        val m = daily(rangeStart = d2, cumulative = true)
        assertEquals(pts(d2 to 30.0, d3 to 60.0) to 0, m[ChartSeries.INVESTED])
    }

    @Test
    fun `daily stock series keep only the estimated buckets inside the range`() {
        val m = daily(rangeStart = d2, cumulative = false)
        assertEquals(pts(d2 to 110.0, d3 to 120.0) to 1, m[ChartSeries.VALUE])
        assertEquals(pts(d2 to 5.0, d3 to 10.0) to 1, m[ChartSeries.PL])
        assertEquals(ChartSeries.coreSeries.toSet(), m.keys)
    }

    @Test
    fun `intraday frame without rows or window has no series`() {
        fun intraday(rows: List<String>?, window: LongRange?) = aggregateFrameSeries(
            timeFrame = TimeFrame.HOURS_6,
            aggregateInvested = spent,
            historical = historical,
            intradayStock = historical,
            subSpentRows = rows,
            window = window,
            nowTsSec = 86_400L * 30,
            rangeStart = null,
            rangeEnd = null,
            spentCumulative = false,
        )
        assertTrue(intraday(rows = null, window = 0L..86_400L).isEmpty())
        assertTrue(intraday(rows = emptyList(), window = null).isEmpty())
    }

    @Test
    fun `intraday frame without the stock rows only has the spent series`() {
        val m = aggregateFrameSeries(
            timeFrame = TimeFrame.HOURS_6,
            aggregateInvested = spent,
            historical = historical,
            intradayStock = null,
            subSpentRows = emptyList(),
            window = 0L..86_400L,
            nowTsSec = 86_400L,
            rangeStart = null,
            rangeEnd = null,
            spentCumulative = false,
        )
        assertEquals(setOf(ChartSeries.INVESTED), m.keys)
    }

    @Test
    fun `wallet line on an intraday frame waits for rows and window`() {
        fun line(rows: List<String>?, window: LongRange?) = walletFrameLine(
            scope = "BTC",
            timeFrame = TimeFrame.MINUTES_15,
            walletData = emptyMap(),
            prices = emptyMap(),
            subWalletRows = rows,
            intraday = emptyMap(),
            daily = emptyMap(),
            currentPrices = emptyMap(),
            nowTsSec = 86_400L,
            window = window,
            today = d3,
            rangeStart = null,
            rangeEnd = null,
        )
        assertNull(line(rows = null, window = 0L..86_400L))
        assertNull(line(rows = emptyList(), window = null))
    }

    @Test
    fun `wallet line on a daily frame is null for an unknown wallet`() {
        val line = walletFrameLine(
            scope = "BTC",
            timeFrame = TimeFrame.DAY,
            walletData = emptyMap(),
            prices = emptyMap(),
            subWalletRows = null,
            intraday = emptyMap(),
            daily = emptyMap(),
            currentPrices = emptyMap(),
            nowTsSec = 0L,
            window = null,
            today = d3,
            rangeStart = null,
            rangeEnd = null,
        )
        assertNull(line)
    }
}
