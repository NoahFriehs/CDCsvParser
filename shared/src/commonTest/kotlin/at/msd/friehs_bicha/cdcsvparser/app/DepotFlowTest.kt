package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the money paid in at a broker bought: both sides are equal, the difference has a name. */
class DepotFlowTest {

    private val labels = DepotFlow.Labels(
        depot = "Kraken", paidIn = "In", paidOut = "Out", sales = "Sales", earlierCash = "Earlier", unassigned = "Open", balance = "Cash", tax = "Tax",
        asset = { "a:$it" }, other = { "Other ($it)" },
    )

    private fun side(m: SankeyModel, column: Int) = m.nodes.filter { it.column == column }.map { it.label to it.value }

    @Test
    fun whatIsLeftOverIsStillCash() {
        val m = DepotFlow.build(500.0, listOf(DepotFlow.Trade("BTC", 350.0, 0.0), DepotFlow.Trade("ETH", 60.0, 35.0)), labels)!!
        assertEquals(listOf("In" to 500.0, "Sales" to 35.0), side(m, 0))
        assertEquals(listOf("a:BTC" to 350.0, "a:ETH" to 60.0, "Open" to 125.0), side(m, 2))
        assertEquals(535.0, m.assetsTotal, 1e-9)
    }

    @Test
    fun moreBoughtThanPaidInCameFromEarlierCash() {
        val m = DepotFlow.build(100.0, listOf(DepotFlow.Trade("BTC", 350.0, 0.0)), labels)!!
        assertEquals(listOf("In" to 100.0, "Earlier" to 250.0), side(m, 0))
        assertEquals(listOf("a:BTC" to 350.0), side(m, 2))
    }

    @Test
    fun theKnownBalanceSplitsTheRest() {
        val trades = listOf(DepotFlow.Trade("ETF", 9_192.0, 0.0))
        val m = DepotFlow.build(10_200.0, trades, labels, balanceEur = 372.0)!!
        assertEquals(listOf("a:ETF" to 9_192.0, "Cash" to 372.0, "Open" to 636.0), side(m, 2))
        // All of the rest is there: nothing is left open.
        assertEquals(listOf("a:ETF" to 9_192.0, "Cash" to 1_008.0), side(DepotFlow.build(10_200.0, trades, labels, 1_008.0)!!, 2))
    }

    @Test
    fun theTaxTakenFromTheCashHasItsName() {
        val t = DepotFlow.parse(listOf("FB;ETF;9792;0;11;0", "FT;36.01"))
        assertEquals(36.01, t.taxEur)
        val m = DepotFlow.build(10_200.0, t.list, labels, balanceEur = 371.99, taxEur = t.taxEur)!!
        assertEquals(listOf("a:ETF" to 9_792.0, "Tax" to 36.01, "Cash" to 371.99), side(m, 2))
        assertEquals(10_200.0, side(DepotFlow.build(10_200.0, t.list, labels, null, t.taxEur)!!, 2).sumOf { it.second }, 1e-9)
    }

    @Test
    fun aKnownBalanceNeedsNoTrade() {
        val m = DepotFlow.build(700.0, emptyList(), labels, balanceEur = 372.0)!!
        assertEquals(listOf("Cash" to 372.0, "Open" to 328.0), side(m, 2))
    }

    @Test
    fun moreThereThanThePeriodExplainsCameFromEarlier() {
        val m = DepotFlow.build(500.0, listOf(DepotFlow.Trade("ETF", 450.0, 0.0)), labels, balanceEur = 372.0)!!
        assertEquals(listOf("In" to 500.0, "Earlier" to 322.0), side(m, 0))
        assertEquals(listOf("a:ETF" to 450.0, "Cash" to 372.0), side(m, 2))
        assertEquals(822.0, m.assetsTotal, 1e-9)
    }

    @Test
    fun aPayoutLeavesOnTheRight() {
        val m = DepotFlow.build(-40.0, listOf(DepotFlow.Trade("BTC", 0.0, 100.0)), labels)!!
        assertEquals(listOf("Sales" to 100.0), side(m, 0))
        assertEquals(listOf("Out" to 40.0, "Open" to 60.0), side(m, 2))
    }

    @Test
    fun smallBuysFoldAndNothingTracedIsNoDiagram() {
        val trades = listOf(DepotFlow.Trade("BTC", 980.0, 0.0), DepotFlow.Trade("A", 10.0, 0.0), DepotFlow.Trade("B", 10.0, 0.0))
        assertEquals(listOf("a:BTC" to 980.0, "Other (2)" to 20.0), side(DepotFlow.build(1000.0, trades, labels)!!, 2))
        assertNull(DepotFlow.build(1000.0, emptyList(), labels))
    }

    @Test
    fun readsTheLinesAndAsksForTheDepotEscaped() {
        val t = DepotFlow.parse(listOf("FB;BTC;350;0;2;0", "FB;ETH;60;35.5;1;1", "FB;-;3", "FB;bad"))
        assertEquals(listOf(DepotFlow.Trade("BTC", 350.0, 0.0), DepotFlow.Trade("ETH", 60.0, 35.5)), t.list)
        assertEquals(3, t.unrated)
        assertEquals("FLOWBUYS;2025-01;2025-12;kraken", DepotFlow.query(YearMonth(2025, 1), YearMonth(2025, 12), "kraken"))
    }
}
