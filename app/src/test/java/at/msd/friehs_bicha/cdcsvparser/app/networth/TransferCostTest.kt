package at.msd.friehs_bicha.cdcsvparser.app.networth

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferCostTest {

    private val d0 = LocalDate.of(2026, 3, 1)
    private val d1 = LocalDate.of(2026, 3, 20)
    private val d2 = LocalDate.of(2026, 5, 2)

    @Test
    fun parsesTheCoreLinesAndSkipsBrokenOnes() {
        val legs = TransferCost.parse(listOf("ETH;2026-03-20;0.100000", "BTC;2026-05-02;-0.01", "bad", "X;notaday;1"))
        assertEquals(listOf(TransferCost.Leg("ETH", d1, 0.1), TransferCost.Leg("BTC", d2, -0.01)), legs)
    }

    @Test
    fun pricesEachLegAtTheCloseOfItsDay() {
        val history = mapOf(
            "ETH" to listOf(d0.toEpochDay() to 1000.0, d1.toEpochDay() to 1500.0, d2.toEpochDay() to 2000.0),
        )
        val legs = listOf(
            TransferCost.Leg("ETH", d1, 0.1),
            // Between two closes: the last one at or before the day.
            TransferCost.Leg("ETH", d1.plusDays(3), -0.04),
        )
        val cost = TransferCost.price(legs, history).getValue("ETH")
        assertEquals(0.1 * 1500.0 - 0.04 * 1500.0, cost.eur, 1e-9)
        assertTrue(cost.known)
    }

    @Test
    fun aLegBeforeTheFirstCloseIsUnknownNotZero() {
        val history = mapOf("ETH" to listOf(d1.toEpochDay() to 1500.0))
        val cost = TransferCost.price(listOf(TransferCost.Leg("ETH", d0, 1.0)), history).getValue("ETH")
        assertEquals(1, cost.unpriced)
        assertFalse(cost.known)
    }

    @Test
    fun aCurrencyWithoutHistoryIsPending() {
        val history = mapOf("ETH" to listOf(d1.toEpochDay() to 0.0))
        val cost = TransferCost.price(listOf(TransferCost.Leg("ETH", d1, 1.0)), history).getValue("ETH")
        assertTrue(cost.pending)
        assertFalse(cost.known)
    }

    @Test
    fun dailyFlowsPriceEachLegAndSkipTheUnpricedOnes() {
        val history = mapOf("ETH" to listOf(d1.toEpochDay() to 1500.0))
        val flows = TransferCost.dailyFlows(
            listOf(TransferCost.Leg("ETH", d0, 1.0), TransferCost.Leg("ETH", d2, -0.1)),
            history,
        )
        assertEquals(listOf(d2 to -150.0), flows)
    }

    @Test
    fun theTotalIsUnknownAsSoonAsOnePartIs() {
        val total = TransferCost.total(listOf(TransferCost.Cost(10.0), TransferCost.Cost(5.0, unpriced = 1)))
        assertEquals(15.0, total.eur, 1e-9)
        assertFalse(total.known)
        assertTrue(TransferCost.total(emptyList()).known)
    }
}
