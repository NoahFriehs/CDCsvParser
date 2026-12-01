package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class WrapUpLinesTest {

    @Test
    fun parsesTheCoreMonth() {
        val m = WrapUpLines.parse(
            listOf(
                "WSP;85;1;120.5",
                "CAT;DINING;10;1",
                "CAT;GROCERIES;75;3",
                "BUD;b1;GROCERIES;100;75;75",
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
    }

    @Test
    fun moversCompareTheMonthsLastCloseWithTheOneBefore() {
        val day = { y: Int, m: Int, d: Int -> LocalDate.of(y, m, d).toEpochDay() }
        val history = mapOf(
            "BTC" to listOf(day(2026, 2, 28) to 100.0, day(2026, 3, 15) to 90.0, day(2026, 3, 31) to 110.0),
            "ETH" to listOf(day(2026, 2, 27) to 10.0, day(2026, 3, 30) to 7.0),
            "ADA" to listOf(day(2026, 3, 2) to 1.0),   // nothing before the month
        )
        val movers = WrapUpLines.movers(YearMonth.of(2026, 3), listOf("BTC", "ETH", "ADA"), history, LocalDate.of(2026, 6, 1))
        assertEquals(listOf("ETH", "BTC"), movers.map { it.currency })
        assertEquals(-0.3, movers[0].change, 1e-9)
        assertEquals(0.1, movers[1].change, 1e-9)
    }

    @Test
    fun returnMetricsCarryThePnlLine() {
        val m = ReturnsMetrics.fromLines(listOf("TWR;INSUFFICIENT;3;0", "MWR;INSUFFICIENT;29", "PNL;-12.50"))!!
        assertEquals(-12.5, m.pnlEur!!, 0.0)
    }
}
