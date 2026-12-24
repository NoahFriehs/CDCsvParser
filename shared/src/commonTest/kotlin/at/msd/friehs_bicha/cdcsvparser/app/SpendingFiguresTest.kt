package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpendingFiguresTest {

    private val oct = YearMonth(2026, 10)
    private val nov = YearMonth(2026, 11)
    private val dec = YearMonth(2026, 12)

    /** 60 EUR on the 3rd of December is no third of a 2000 EUR habit. */
    @Test
    fun theAverageLeavesTheRunningMonthOut() {
        val h = SpendingLines.SpendHistory(listOf(oct to 2000.0, nov to 2000.0, dec to 60.0), null)
        assertEquals(2000.0, h.average(dec)!!, 1e-9)
        assertEquals(4060.0 / 3, h.average(YearMonth(2027, 1))!!, 1e-9)
        assertNull(SpendingLines.SpendHistory(listOf(dec to 60.0), null).average(dec))
    }

    /** "Set a budget" for a category that has one changes that one: a second would count and alert next to it. */
    @Test
    fun aCategoryHasOneBudget() {
        val budgets = listOf(SpendingLines.BudgetStatus("b1", "GROCERIES", 300.0, 10.0, 3.0, 0.0))
        assertEquals("b1", SpendingLines.budgetIdFor("GROCERIES", budgets))
        assertNull(SpendingLines.budgetIdFor("DINING", budgets))
    }
}
