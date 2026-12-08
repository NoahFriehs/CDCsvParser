package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.IncomeLines
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The core's income lines parsed for the Income screen. */
class IncomeLinesTest {

    private val lines = listOf(
        "IM;2025-02;2;0.5;1.5",
        "IM;2025-03;4;1.1;2.9",
        "IS;IE00B4L5Y983;4;4;1;IRREGULAR;2025-03-10;2",
        "IS;CASH;2;2;1;IRREGULAR;2025-02-01;2",
        "IT;6;4.4;4",
        "IX;2026-02-01;CASH;2",
        "IX;2026-03-10;IE00B4L5Y983;2",
        "II;M:2025-03;9,10",
        "II;S:CASH;1,2",
        "IW;NOPRICE;3",
        "IW;NOQTY;OTHER",
        "IS;broken",
    )

    @Test
    fun parsesEveryKind() {
        val d = IncomeLines.parse(lines)
        assertEquals(listOf(YearMonth.of(2025, 2), YearMonth.of(2025, 3)), d.months.map { it.month })
        assertEquals(2.9, d.months[1].netEur, 1e-9)
        assertEquals(2, d.sources.size)
        assertEquals("IE00B4L5Y983", d.sources[0].source)
        assertEquals(IncomeLines.Cadence.IRREGULAR, d.sources[0].cadence)
        assertEquals(LocalDate.of(2025, 3, 10), d.sources[0].lastDay)
        assertEquals(6.0, d.gross12mEur, 0.0)
        assertEquals(4.4, d.net12mEur, 0.0)
        assertEquals(4.0, d.projectedEur, 0.0)
        assertEquals(LocalDate.of(2026, 2, 1), d.expected[0].day)
        assertEquals(listOf(9, 10), d.rows["M:2025-03"])
        assertEquals(listOf(1, 2), d.rows["S:CASH"])
        assertEquals(3, d.unpriced)
        assertEquals(setOf("OTHER"), d.noQty)
    }

    @Test
    fun emptyWithoutMonths() {
        assertTrue(IncomeLines.parse(listOf("IT;0;0;0")).isEmpty)
    }

    @Test
    fun chartFillsMonthsWithoutAPaymentWithZero() {
        val d = IncomeLines.parse(lines)
        val months = IncomeLines.chartMonths(d.months, YearMonth.of(2025, 6))
        assertEquals((2..6).map { YearMonth.of(2025, it) }, months.map { it.first })
        assertEquals(listOf(2.0, 4.0, 0.0, 0.0, 0.0), months.map { it.second })
    }

    @Test
    fun chartKeepsTheLast24Months() {
        val d = IncomeLines.parse(lines)
        val months = IncomeLines.chartMonths(d.months, YearMonth.of(2028, 1))
        assertEquals(24, months.size)
        assertEquals(YearMonth.of(2026, 2), months.first().first)
    }
}
