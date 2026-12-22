package at.msd.friehs_bicha.cdcsvparser.ui.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
    fun aReturnBelowTotalLossIsNoPercentage() {
        // A P/L that jumps against the value (a price landing mid-series)
        // reads as more paid in than the bucket holds: no return below -100 %.
        val value = pts(1000.0, 1000.0)
        val pl = pts(0.0, -2500.0)
        val c = ChartRangeChange.of(ChartSeries.VALUE, value, pl = pl)!!
        assertEquals(-2500.0, c.amount, 1e-9)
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
    fun profitRewardsAndSpendHaveNoPercentage() {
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
}
