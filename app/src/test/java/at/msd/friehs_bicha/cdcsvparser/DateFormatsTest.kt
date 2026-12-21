package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DateFormatsTest {

    private val day = LocalDate.of(2026, 3, 20)

    @Test
    fun aDayReadsInTheLocaleWithItsYear() {
        assertEquals("Mar 20, 2026", DateFormats.day(day, "en-US"))
        assertEquals("20.03.2026", DateFormats.day(day, "de-DE"))
    }

    @Test
    fun aDayWithTimeAddsTheShortTime() {
        val text = DateFormats.dayTime(LocalDateTime.of(2026, 3, 20, 11, 0), "de-DE")
        assertTrue(text, text.startsWith("20.03.2026") && text.endsWith("11:00"))
    }

    @Test
    fun aShortDayIsTheLocaleShortStyle() {
        assertEquals("3/20/26", DateFormats.shortDay(day, "en-US"))
        assertEquals("20.03.26", DateFormats.shortDay(day, "de-DE"))
    }

    @Test
    fun theAxisMonthIsCompact() {
        assertEquals("Mar 26", DateFormats.axisMonth(YearMonth.from(day), "en-US"))
    }
}
