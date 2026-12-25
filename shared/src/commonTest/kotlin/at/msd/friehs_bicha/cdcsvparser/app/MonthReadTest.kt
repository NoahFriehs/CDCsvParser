package at.msd.friehs_bicha.cdcsvparser.app

import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MonthReadTest {

    private val may = YearMonth(2026, 5)
    private val april = YearMonth(2026, 4)

    @Test
    fun aReadNeverShowsUnderAnotherMonth() {
        val held = MonthRead(may, 500.0)
        assertEquals(500.0, held.of(may))
        assertNull(held.of(april))                              // stepped back, not read yet
    }

    @Test
    fun nothingReadAndReadAsUnknownAreBothNull() {
        val none: MonthRead<Double>? = null
        assertNull(none.of(may))
        assertNull(MonthRead<Double>(april, null).of(april))
    }
}
