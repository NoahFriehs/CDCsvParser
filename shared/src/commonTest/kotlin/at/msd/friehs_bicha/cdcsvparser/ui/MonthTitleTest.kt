package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

class MonthTitleTest {

    @Test
    fun monthTitleReadsAsAStandAloneMonthInBothAppLanguages() {
        val month = YearMonth(2026, 12)
        assertEquals("December 2026", monthTitle(month, "en"))
        assertEquals("Dezember 2026", monthTitle(month, "de"))
        assertEquals("März 2027", monthTitle(YearMonth(2027, 3), "de"))
    }
}
