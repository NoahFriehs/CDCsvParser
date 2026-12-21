package at.msd.friehs_bicha.cdcsvparser.app.networth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate

class TransferCostTest {

    private val d0 = LocalDate(2025, 3, 1)
    private val d1 = LocalDate(2026, 3, 20)
    private val d2 = LocalDate(2026, 5, 2)

    private fun leg(currency: String, day: LocalDate, qty: Double, eur: Double = 0.0) =
        TransferCost.Leg(currency, day, qty, eur)

    @Test
    fun parsesTheCoreLinesAndSkipsBrokenOnes() {
        val legs = TransferCost.parse(listOf("ETH;2026-03-20;0.100000;0.000000", "BTC;2026-05-02;0;-140.5", "bad", "X;notaday;1;0"))
        assertEquals(listOf(leg("ETH", d1, 0.1), leg("BTC", d2, 0.0, -140.5)), legs)
    }

    @Test
    fun theExportValueNeedsNoPrice() {
        val cost = TransferCost.price(listOf(leg("CRO", d0, 0.0, 250.0)), emptyMap()).getValue("CRO")
        assertEquals(250.0, cost.eur, 1e-9)
        assertTrue(cost.known)
        assertEquals(0, cost.estimated)
    }

    @Test
    fun anUnvaluedLegTakesTheCloseOfItsDay() {
        val history = mapOf(
            "ETH" to listOf(d0.toEpochDays() to 1000.0, d1.toEpochDays() to 1500.0, d2.toEpochDays() to 2000.0),
        )
        val legs = listOf(leg("ETH", d1, 0.1), leg("ETH", d1.plusDays(3), -0.04))
        val cost = TransferCost.price(legs, history).getValue("ETH")
        assertEquals(0.1 * 1500.0 - 0.04 * 1500.0, cost.eur, 1e-9)
        assertEquals(0, cost.estimated)
    }

    @Test
    fun aLegBeforeTheHistoryIsEstimatedAtTheOldestClose() {
        val history = mapOf("ETH" to listOf(d1.toEpochDays() to 1500.0, d2.toEpochDays() to 2000.0))
        val cost = TransferCost.price(listOf(leg("ETH", d0, 1.0)), history).getValue("ETH")
        assertEquals(1500.0, cost.eur, 1e-9)
        assertEquals(1, cost.estimated)
        assertTrue(cost.known)
    }

    @Test
    fun anUnvaluedLegWithoutHistoryIsPending() {
        val cost = TransferCost.price(
            listOf(leg("ETH", d1, 1.0, 20.0)),
            mapOf("ETH" to listOf(d1.toEpochDays() to 0.0)),
            historyLoading = true,
        ).getValue("ETH")
        assertTrue(cost.pending)
        assertFalse(cost.known)
    }

    @Test
    fun aFinishedPassWithoutHistoryFallsBackToTodaysPriceThenLeavesItOut() {
        val legs = listOf(leg("XYZ", d1, 2.0), leg("NOPE", d1, 1.0))
        val costs = TransferCost.price(legs, emptyMap(), historyLoading = false, todayPrices = mapOf("XYZ" to 3.0))
        assertEquals(6.0, costs.getValue("XYZ").eur, 1e-9)
        assertEquals(1, costs.getValue("XYZ").estimated)
        assertTrue(costs.getValue("NOPE").known)
        assertEquals(1, costs.getValue("NOPE").unpriced)
        assertEquals("transfer cost: pending [], estimated [XYZ], unpriced [NOPE]", TransferCost.describe(costs))
        // While the pass runs a missing history is only pending.
        assertTrue(TransferCost.price(legs, emptyMap(), historyLoading = true).getValue("XYZ").pending)
    }

    @Test
    fun dailyFlowsAddTheExportValueAndThePricedQty() {
        val history = mapOf("ETH" to listOf(d1.toEpochDays() to 1500.0))
        val flows = TransferCost.dailyFlows(listOf(leg("ETH", d2, -0.1, 30.0)), history)
        assertEquals(listOf(d2 to 30.0 - 150.0), flows)
    }

    @Test
    fun theTotalCarriesEstimatesAndPending() {
        val total = TransferCost.total(listOf(TransferCost.Cost(10.0, estimated = 2), TransferCost.Cost(5.0, pending = true)))
        assertEquals(15.0, total.eur, 1e-9)
        assertEquals(2, total.estimated)
        assertFalse(total.known)
        assertTrue(TransferCost.total(emptyList()).known)
    }
}
