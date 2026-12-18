package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.widget.MonthSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.util.Locale

class MonthSnapshotTest {

    private val dec = YearMonth.of(2026, 12)
    private val now = LocalDateTime.of(2026, 12, 18, 12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun cat(c: String, eur: Double) = SpendingLines.CategorySpend(c, eur, 1)
    private fun bud(c: String, limit: Double, spent: Double) =
        SpendingLines.BudgetStatus("b-$c", c, limit, spent, spent / limit * 100, 0.0)
    private fun fm(month: YearMonth, save: Double, bank: Boolean) =
        FlowLines.Month(month, 3000.0, 0.0, 0.0, 0.0, 0.0, 0.0, save, bank)

    @Test
    fun `the month's spend, the budgets' room and the saving`() {
        val s = MonthSnapshot.of(
            dec,
            listOf(cat("GROCERIES", 412.0), cat("HOUSING", 950.0), cat("DINING", 50.0)),
            listOf(bud("GROCERIES", 500.0, 412.0), bud("HOUSING", 900.0, 950.0), bud("TRAVEL", 300.0, 0.0), bud("DINING", 60.0, 50.0)),
            fm(dec, 640.0, true),
            now, "EUR", 1.0,
        )
        assertEquals(1412.0, s.spentEur, 1e-9)
        assertEquals(1760.0, s.budgetLimitEur!!, 1e-9)
        assertEquals(1412.0, s.budgetSpentEur, 1e-9)
        // Over budget first, then the least left; at most three.
        assertEquals(listOf("HOUSING", "DINING", "GROCERIES"), s.tight.map { it.category })
        assertEquals(-50.0, s.tight.first().leftEur, 1e-9)
        assertEquals(640.0, s.savedEur!!, 1e-9)
        assertEquals(1412.0 / 1760.0, s.budgetShare!!, 1e-9)
    }

    @Test
    fun `no budget, no bank month - nothing invented`() {
        val s = MonthSnapshot.of(dec, listOf(cat("DINING", 20.0)), emptyList(), fm(dec, 0.0, false), now, "EUR", 1.0)
        assertNull(s.budgetLimitEur)
        assertNull(s.budgetShare)
        assertTrue(s.tight.isEmpty())
        assertNull(s.savedEur)
        // Another month's flows are no saving of this one.
        assertNull(MonthSnapshot.of(dec, emptyList(), emptyList(), fm(dec.minusMonths(1), 5.0, true), now, "EUR", 1.0).savedEur)
    }

    @Test
    fun `stale after a day or in a later month`() {
        val s = MonthSnapshot.of(dec, emptyList(), emptyList(), null, now, "EUR", 1.0)
        assertFalse(s.isStale(now + 60_000, ZoneOffset.UTC))
        assertTrue(s.isStale(now + 25 * 3_600_000L, ZoneOffset.UTC))
        val jan = LocalDateTime.of(2027, 1, 1, 0, 30).toInstant(ZoneOffset.UTC).toEpochMilli()
        assertTrue(s.copy(writtenAtMs = jan - 60_000).isStale(jan, ZoneOffset.UTC))
    }

    @Test
    fun `amounts in the display currency, masked in privacy mode, round trip`() {
        val s = MonthSnapshot.of(dec, listOf(cat("DINING", 1234.4)), emptyList(), null, now, "USD", 1.1)
        assertEquals("1,358 $", s.amountText(s.spentEur, false, Locale.US))
        assertEquals(Privacy.MASK, s.amountText(s.spentEur, true, Locale.US))
        assertEquals(s, MonthSnapshot.decode(MonthSnapshot.encode(s)))
        assertNull(MonthSnapshot.decode("{"))
    }
}
