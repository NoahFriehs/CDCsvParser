package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The charts convert each point at its own day's rate: a new daily table alone must redraw them. */
class DisplayCurrencyChartKeyTest {

    @Test
    fun aNewDailyTableChangesTheKey() {
        val before = DisplayCurrency.State("USD", 1.08, listOf(20_000L to 1.10))
        val after = before.copy(daily = listOf(20_000L to 1.10, 20_001L to 1.09))
        assertNotEquals(before.chartKey, after.chartKey)
    }

    @Test
    fun theSameStateKeepsTheKey() {
        val s = DisplayCurrency.State("USD", 1.08, listOf(20_000L to 1.10))
        assertEquals(s.chartKey, s.chartKey)
    }
}
