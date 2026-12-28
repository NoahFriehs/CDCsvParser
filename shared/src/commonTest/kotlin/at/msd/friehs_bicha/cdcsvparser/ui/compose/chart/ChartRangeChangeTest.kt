package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The line chart's change over the shown range: money paid in is never a
 * gain on the value line, and a percentage appears only where it means
 * something.
 */
class ChartRangeChangeTest {

    private fun pts(vararg v: Double) = v.mapIndexed { i, x -> ChartPoint("2026-0${i + 1}", x) }

    @Test
    fun valueCountsTheProfitNotTheDeposit() {
        // 1000 -> +10 % -> 1100, then 900 paid in -> 2000, then +10 % -> 2200.
        val value = pts(1000.0, 1100.0, 2000.0, 2200.0)
        // P/L = value - money in (1000, then 1900 from the third bucket).
        val pl = pts(0.0, 100.0, 100.0, 300.0)
        val c = ChartRangeChange.of(ChartSeries.VALUE, value, pl = pl)!!
        assertEquals(300.0, c.amount, 1e-9)
        assertEquals(1.1 * 1.0 * 1.1 - 1.0, c.fraction!!, 1e-9)
    }

    @Test
    fun touchedPointEndsTheChange() {
        val value = pts(1000.0, 1100.0, 2000.0, 2200.0)
        val pl = pts(0.0, 100.0, 100.0, 300.0)
        val c = ChartRangeChange.of(ChartSeries.VALUE, value, pl = pl, toKey = "2026-02")!!
        assertEquals(100.0, c.amount, 1e-9)
        assertEquals(0.10, c.fraction!!, 1e-9)
    }

    @Test
    fun estimatedLeadingPointsAreNoStart() {
        val value = pts(500.0, 1000.0, 1100.0)
        val pl = pts(-500.0, 0.0, 100.0)
        val c = ChartRangeChange.of(ChartSeries.VALUE, value, estimatedCount = 1, pl = pl)!!
        assertEquals(100.0, c.amount, 1e-9)
        assertEquals(0.10, c.fraction!!, 1e-9)
    }

    @Test
    fun valueWithoutProfitAndLossShowsNothing() {
        assertNull(ChartRangeChange.of(ChartSeries.VALUE, pts(1.0, 2.0), pl = null))
        // A P/L on other buckets (a part still loading) is no basis either.
        assertNull(ChartRangeChange.of(ChartSeries.VALUE, pts(1.0, 2.0), pl = listOf(ChartPoint("x", 0.0))))
    }

    @Test
    fun aBucketWithoutValueIsLeftOutOfTheReturn() {
        // Empty first bucket, then 1000 paid in, then +5 %.
        val value = pts(0.0, 1000.0, 1050.0)
        val pl = pts(0.0, 0.0, 50.0)
        val c = ChartRangeChange.of(ChartSeries.VALUE, value, pl = pl)!!
        assertEquals(50.0, c.amount, 1e-9)
        assertEquals(0.05, c.fraction!!, 1e-9)
    }

    @Test
    fun aLargePaymentIntoASmallPotStillHasAReturn() {
        // 10 held, 1000 paid in, 60 lost on them within the bucket; then +10 %.
        // Set against the 10 alone that is -600 % and the percentage was gone.
        val value = pts(10.0, 950.0, 1045.0)
        val pl = pts(0.0, -60.0, 35.0)
        val c = ChartRangeChange.of(ChartSeries.VALUE, value, pl = pl)!!
        assertEquals(35.0, c.amount, 1e-9)
        assertEquals((1.0 - 60.0 / 1010.0) * 1.1 - 1.0, c.fraction!!, 1e-9)
    }

    @Test
    fun aLossBeyondTheCapitalIsNoPercentage() {
        // Nothing paid in, more lost than held (a price still landing).
        val c = ChartRangeChange.of(ChartSeries.VALUE, pts(1000.0, -500.0), pl = pts(0.0, -1500.0))!!
        assertEquals(-1500.0, c.amount, 1e-9)
        assertNull(c.fraction)
    }

    @Test
    fun netWorthIsThePlainChange() {
        val c = ChartRangeChange.of(ChartSeries.NET_WORTH, pts(10_000.0, 12_500.0))!!
        assertEquals(2_500.0, c.amount, 1e-9)
        assertEquals(0.25, c.fraction!!, 1e-9)
        // A start at or below zero has no percentage.
        assertNull(ChartRangeChange.of(ChartSeries.NET_WORTH, pts(-100.0, 400.0))!!.fraction)
    }

    @Test
    fun aNearZeroStartIsNoNetWorthPercentage() {
        val c = ChartRangeChange.of(ChartSeries.NET_WORTH, pts(120.0, 48_000.0))!!
        assertEquals(47_880.0, c.amount, 1e-9)
        assertNull(c.fraction)
    }

    @Test
    fun netWorthCountsFromThePickedDay() {
        val points = pts(120.0, 20_000.0, 25_000.0)
        val c = ChartRangeChange.of(ChartSeries.NET_WORTH, points, netWorthFrom = LocalDate(2026, 2, 10))!!
        assertEquals("2026-02", c.fromKey)
        assertEquals(5_000.0, c.amount, 1e-9)
        assertEquals(0.25, c.fraction!!, 1e-9)
        // A day before the range changes nothing.
        assertEquals("2026-01", ChartRangeChange.of(ChartSeries.NET_WORTH, points, netWorthFrom = LocalDate(2020, 1, 1))!!.fromKey)
    }

    @Test
    fun profitCarriesTheReturnOfTheValueLine() {
        val value = pts(1000.0, 1100.0, 2000.0, 2200.0)
        val pl = pts(0.0, 100.0, 100.0, 300.0)
        val onValue = ChartRangeChange.of(ChartSeries.VALUE, value, pl = pl)!!
        assertEquals(onValue, ChartRangeChange.of(ChartSeries.PL, pl, value = value))
    }

    @Test
    fun rewardsAreAYieldOnTheAverageValue() {
        val c = ChartRangeChange.of(ChartSeries.BONUS, pts(10.0, 20.0, 40.0), value = pts(900.0, 1000.0, 1100.0))!!
        assertEquals(30.0, c.amount, 1e-9)
        assertEquals(0.03, c.fraction!!, 1e-9)
    }

    private fun month(m: Int, income: Double, bank: Boolean = true) =
        FlowLines.Month(YearMonth(2026, m), income, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, bank)

    @Test
    fun spendIsSetAgainstTheTimeBeforeAndTheIncome() {
        val daily = listOf(
            DailyPoint(LocalDate(2026, 1, 15), 100.0),
            DailyPoint(LocalDate(2026, 2, 15), 150.0),
            DailyPoint(LocalDate(2026, 3, 15), 300.0),
            DailyPoint(LocalDate(2026, 4, 2), 25.0),
        )
        val months = listOf(month(2, 1000.0), month(3, 2000.0), month(4, 9000.0))
        fun compare(firstDay: LocalDate, today: LocalDate = LocalDate(2026, 4, 10)) =
            SpentComparison.of(daily, months, firstDay, today, "2026-02", "2026-04")!!
        // March 1 - April 10 (41 days) against the 41 days before (January 19 on).
        assertEquals(325.0 / 150.0 - 1.0, compare(LocalDate(2025, 1, 1)).toPrevious!!, 1e-9)
        // Only March is whole: 300 of 2000.
        assertEquals(0.15, compare(LocalDate(2025, 1, 1)).ofIncome!!, 1e-9)
        // The time before reaches past the first entry: nothing to compare with.
        assertNull(compare(LocalDate(2026, 2, 1)).toPrevious)
        // Months without bank data have no known income.
        assertNull(SpentComparison.of(daily, listOf(month(3, 0.0, bank = false)), LocalDate(2025, 1, 1), LocalDate(2026, 4, 10), "2026-02", "2026-04")!!.ofIncome)
    }

    @Test
    fun aSeriesWithoutItsBasisHasNoPercentage() {
        val pl = ChartRangeChange.of(ChartSeries.PL, pts(-50.0, 150.0))!!
        assertEquals(200.0, pl.amount, 1e-9)
        assertNull(pl.fraction)
        val bonus = ChartRangeChange.of(ChartSeries.BONUS, pts(10.0, 25.0))!!
        assertEquals(15.0, bonus.amount, 1e-9)
        assertNull(bonus.fraction)
    }

    @Test
    fun spendAfterTheStartPointInBothShapes() {
        // Σ on: the running total's change.
        assertEquals(300.0, ChartRangeChange.of(ChartSeries.SPENT, pts(1000.0, 1100.0, 1300.0))!!.amount, 1e-9)
        // Σ off: each later bucket's own spend.
        val flow = ChartRangeChange.of(ChartSeries.SPENT, pts(1000.0, 100.0, 200.0), spentCumulative = false)!!
        assertEquals(300.0, flow.amount, 1e-9)
        assertNull(flow.fraction)
    }

    @Test
    fun onePointOrAnUnknownTouchIsNoChange() {
        assertNull(ChartRangeChange.of(ChartSeries.NET_WORTH, pts(1.0)))
        assertNull(ChartRangeChange.of(ChartSeries.NET_WORTH, pts(1.0, 2.0), toKey = "nope"))
        // The touched first point: nothing changed yet.
        assertNull(ChartRangeChange.of(ChartSeries.NET_WORTH, pts(1.0, 2.0), toKey = "2026-01"))
    }

    /** From the empty day before the first purchase: 1000 paid, 970 at the close, 1000 a day later. */
    @Test
    fun theFirstPurchaseCountsAtTheMoneyPaid() {
        val c = ChartRangeChange.of(ChartSeries.VALUE, pts(0.0, 970.0, 1000.0), pl = pts(0.0, -30.0, 0.0))!!
        assertEquals(0.0, c.amount, 1e-9)
        assertEquals(0.0, c.fraction!!, 1e-9)
    }
}
