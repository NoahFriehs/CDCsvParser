package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChartSpendingTest {

    private fun day(d: Int, month: Int = 12) = LocalDate(2026, month, d)
    private val rows = listOf("DAY;2026-12-02;40", "DAY;2026-12-05;-10.5", "DAY;bad;1", "CAT;x;1", "DAY;2026-12-06;x")

    @Test
    fun spendDaysParseAndMalformedLinesAreLeftOut() {
        assertEquals(listOf(DailyPoint(day(2), 40.0), DailyPoint(day(5), -10.5)), parseSpendDays(rows))
    }

    @Test
    fun aDayWithoutAPaymentIsZeroUpToToday() {
        val dense = denseSpending(parseSpendDays(rows), day(7))
        assertEquals((1..7).map { day(it) }, dense.map { it.date })
        assertEquals(listOf(0.0, 40.0, 0.0, 0.0, -10.5, 0.0, 0.0), dense.map { it.value })
        assertTrue(denseSpending(emptyList(), day(7)).isEmpty())
    }

    @Test
    fun theChangeOverTheWholeLineIsAllSpending() {
        val dense = denseSpending(parseSpendDays(rows), day(7))
        for (cumulative in listOf(false, true)) {
            val line = spendingLine(dense, TimeFrame.DAY, cumulative, null, null)
            assertEquals(29.5, ChartRangeChange.of(ChartSeries.SPENT, line, spentCumulative = cumulative)!!.amount, 1e-9)
        }
        // The running total carries what was spent before the range.
        assertEquals(40.0, spendingLine(dense, TimeFrame.DAY, true, day(3), null).first().value, 1e-9)
    }

    @Test
    fun theInvestedRunningTotalHoldsCoinsMovedInWithoutACost() {
        val flow = investedFlow(
            listOf(DailyPoint(day(1), 100.0), DailyPoint(day(9), 50.0)),
            listOf(DailyPoint(day(4), 25.0), DailyPoint(day(1), 5.0), DailyPoint(day(5), 0.0)),
        )
        assertEquals(listOf(DailyPoint(day(1), 105.0), DailyPoint(day(4), 25.0), DailyPoint(day(9), 50.0)), flow)
        assertEquals(180.0, cumulative(bucketize(flow, TimeFrame.DAY, isFlow = true)).last().value, 1e-9)
    }

    @Test
    fun spendingIsOfferedOnlyWhereItHasAMeaning() {
        fun offered(spending: Boolean = true, assets: Boolean = true, part: ChartPart = ChartPart.ALL, overlay: Boolean = false, frame: TimeFrame = TimeFrame.DAY) =
            offeredSeries(spending, assets, part, overlay, frame)
        assertEquals(ChartSeries.chipOrder, offered())
        assertFalse(ChartSeries.SPENT in offered(spending = false))
        assertFalse(ChartSeries.SPENT in offered(part = ChartPart.CRYPTO))
        assertFalse(ChartSeries.NET_WORTH in offered(part = ChartPart.CRYPTO))
        assertFalse(ChartSeries.INVESTED in offered(assets = false))
        // Alone it draws by days on any interval; the overlay's grid is one interval for all.
        assertTrue(ChartSeries.SPENT in offered(frame = TimeFrame.HOURS_6))
        assertFalse(ChartSeries.SPENT in offered(overlay = true, frame = TimeFrame.HOURS_6))
    }

    @Test
    fun spendingNeverGoesFinerThanADay() {
        val s = ChartPanelState(ChartPart.ALL, TimeFrame.DAY)
        s.pickPreset(ChartRange.ONE_MONTH)
        assertEquals(TimeFrame.HOURS_6, s.frameOf(ChartSeries.INVESTED))
        assertEquals(TimeFrame.HOURS_6, s.frameOf(null))
        assertEquals(TimeFrame.DAY, s.frameOf(ChartSeries.SPENT))
        assertEquals(TimeFrame.DAY, ChartPanelState(ChartPart.ALL, TimeFrame.MINUTES_15).frameOf(ChartSeries.SPENT))
        assertEquals(TimeFrame.MONTH, ChartPanelState(ChartPart.ALL, TimeFrame.MONTH).frameOf(ChartSeries.SPENT))
    }
}
