package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DateFormatsTest {

    private val day = LocalDate.of(2026, 3, 20)

    @Test
    fun aDayReadsInTheLocaleWithItsYear() {
        assertEquals("Mar 20, 2026", DateFormats.day(day, Locale.US))
        assertEquals("20.03.2026", DateFormats.day(day, Locale.GERMANY))
    }

    @Test
    fun aDayWithTimeAddsTheShortTime() {
        val text = DateFormats.dayTime(LocalDateTime.of(2026, 3, 20, 11, 0), Locale.GERMANY)
        assertTrue(text, text.startsWith("20.03.2026") && text.endsWith("11:00"))
    }

    @Test
    fun aShortDayIsTheLocaleShortStyle() {
        assertEquals("3/20/26", DateFormats.shortDay(day, Locale.US))
        assertEquals("20.03.26", DateFormats.shortDay(day, Locale.GERMANY))
    }

    @Test
    fun theAxisMonthIsCompact() {
        assertEquals("Mar 26", day.format(DateFormats.axisMonth(Locale.US)))
    }
}
