package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WrapUpLinesTest {

    @Test
    fun parsesTheCoreMonth() {
        val m = WrapUpLines.parse(
            listOf(
                "WSP;85;1;120.5",
                "CAT;DINING;10;1",
                "CAT;GROCERIES;75;3",
                "BUD;b1;GROCERIES;100;75;75;0",
                "WCR;342.81;8.93;3",
                "WMV;BTC;0.0004",
                "WMV;CRO;666.91",
            ),
        )!!
        assertEquals(85.0, m.spentEur, 0.0)
        assertEquals(120.5, m.previousSpentEur, 0.0)
        assertEquals("GROCERIES", m.categories.first().category)   // largest first
        assertEquals(1, m.budgets.size)
        assertEquals(342.81, m.investedEur, 0.0)
        assertEquals(3, m.rewards)
        assertEquals(mapOf("BTC" to 0.0004, "CRO" to 666.91), m.moved)
        assertNull(WrapUpLines.parse(listOf("WSP;85;1;120.5")))   // no crypto line: not a wrap-up
        assertEquals(emptyList<String>(), m.skipped)
    }

    @Test
    fun readsTheWalletsLeftOut() {
        val m = WrapUpLines.parse(listOf("WSP;0;0;0", "WCR;0;0;0", "WSKIP;CRO", "WSKIP;", "WSKIP;ETH"))!!
        assertEquals(listOf("CRO", "ETH"), m.skipped)
    }

    @Test
    fun moversCompareTheMonthsLastCloseWithTheOneBefore() {
        val day = { y: Int, m: Int, d: Int -> LocalDate(y, m, d).toEpochDays() }
        val history = mapOf(
            "BTC" to listOf(day(2026, 2, 28) to 100.0, day(2026, 3, 15) to 90.0, day(2026, 3, 31) to 110.0),
            "ETH" to listOf(day(2026, 2, 27) to 10.0, day(2026, 3, 30) to 7.0),
            "ADA" to listOf(day(2026, 3, 2) to 1.0),   // nothing before the month
        )
        val movers = WrapUpLines.movers(YearMonth(2026, 3), listOf("BTC", "ETH", "ADA"), history, LocalDate(2026, 6, 1))
        assertEquals(listOf("ETH", "BTC"), movers.map { it.currency })
        assertEquals(-0.3, movers[0].change, 1e-9)
        assertEquals(0.1, movers[1].change, 1e-9)
    }

    @Test
    fun aMoveInEurCountsTheBalanceTheMonthBeganWith() {
        val day = { m: Int, d: Int -> LocalDate(2026, m, d).toEpochDays() }
        val closes = listOf(day(2, 28) to 100.0, day(3, 31) to 90.0)
        val balances = mapOf(
            "BTC" to listOf(day(1, 5) to 2.0, day(3, 10) to 5.0),   // the buy in March does not count
            "ETH" to listOf(day(3, 10) to 5.0),                    // nothing held before
        )
        val movers = WrapUpLines.movers(
            YearMonth(2026, 3), listOf("BTC", "ETH"), mapOf("BTC" to closes, "ETH" to closes), LocalDate(2026, 6, 1), balances,
        ).associateBy { it.currency }
        assertEquals(-20.0, movers.getValue("BTC").eur!!, 1e-9)
        assertEquals(null, movers.getValue("ETH").eur)
        assertEquals(-0.1, movers.getValue("ETH").change, 1e-9)
    }

    @Test
    fun movesSplitIntoWinnersAndLosers() {
        val sides = WrapUpLines.split(
            listOf(0.1, -0.9, 0.0, 0.5, -0.2).mapIndexed { i, c -> WrapUpLines.Mover("C$i", c) },
        )
        assertEquals(listOf(0.5, 0.1), sides.winners.map { it.change })
        assertEquals(listOf(-0.9, -0.2), sides.losers.map { it.change })
        assertEquals(WrapUpLines.Sides(emptyList(), emptyList()), WrapUpLines.split(emptyList()))
    }

    @Test
    fun returnMetricsCarryThePnlLine() {
        val m = ReturnsMetrics.fromLines(listOf("TWR;INSUFFICIENT;3;0", "MWR;INSUFFICIENT;29", "PNL;-12.50"))!!
        assertEquals(-12.5, m.pnlEur!!, 0.0)
    }

    @Test
    fun sharesWeighBalanceTimesCloseOnTheDay() {
        val shares = WrapUpLines.sharesOn(
            day = 10,
            balances = mapOf(
                "BTC" to listOf(1L to 1.0, 9L to 2.0, 11L to 5.0),   // 2 held on day 10
                "DOGE" to listOf(1L to 1000.0),
                "OLD" to listOf(1L to 1.0, 5L to 0.0),               // sold
                "NOPRICE" to listOf(1L to 3.0),
            ),
            history = mapOf(
                "BTC" to listOf(9L to 45.0, 10L to 49.5),
                "DOGE" to listOf(8L to 0.001),
                "OLD" to listOf(10L to 100.0),
            ),
        )
        assertEquals(setOf("BTC", "DOGE"), shares.keys)
        assertEquals(99.0 / 100.0, shares.getValue("BTC"), 1e-12)
        assertEquals(1.0 / 100.0, shares.getValue("DOGE"), 1e-12)
    }

    @Test
    fun smallPositionsDropBelowTheThreshold() {
        val movers = listOf(WrapUpLines.Mover("DOGE", 0.5), WrapUpLines.Mover("BTC", 0.1), WrapUpLines.Mover("OLD", -0.9))
        val shares = mapOf("BTC" to 0.99, "DOGE" to 0.01)
        assertEquals(listOf("DOGE", "BTC"), WrapUpLines.aboveShare(movers, shares, 0.01).map { it.currency })
        assertEquals(listOf("BTC"), WrapUpLines.aboveShare(movers, shares, 0.02).map { it.currency })
        // A held coin without a close is of unknown size: kept, not hidden as small.
        assertEquals(listOf("BTC", "OLD"), WrapUpLines.aboveShare(movers, shares, 0.02, setOf("OLD")).map { it.currency })
        val balances = mapOf("OLD" to listOf(1L to 5.0), "GONE" to listOf(1L to 0.0), "BTC" to listOf(1L to 1.0))
        assertEquals(setOf("OLD"), WrapUpLines.unpricedOn(2L, balances, mapOf("BTC" to listOf(1L to 100.0))))
        assertEquals(0.005, WrapUpLines.parsePercent(" 0,5 ")!!, 1e-12)
        assertEquals(0.0, WrapUpLines.parsePercent("0")!!, 0.0)
        assertNull(WrapUpLines.parsePercent("101"))
        assertNull(WrapUpLines.parsePercent("x"))
    }
}
