package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth
import java.util.Locale

class MonthTitleTest {

    @Test
    fun monthTitleReadsAsAStandAloneMonthInBothAppLanguages() {
        val month = YearMonth.of(2026, 12)
        assertEquals("December 2026", monthTitle(month, Locale.ENGLISH))
        assertEquals("Dezember 2026", monthTitle(month, Locale.GERMAN))
        assertEquals("März 2027", monthTitle(YearMonth.of(2027, 3), Locale.GERMAN))
    }
}
