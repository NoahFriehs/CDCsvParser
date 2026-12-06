package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.bucketEndDay
import at.msd.friehs_bicha.cdcsvparser.ui.compose.compactEuro
import at.msd.friehs_bicha.cdcsvparser.ui.compose.inDisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Test
import java.time.LocalDate

class DisplayCurrencyTest {

    private val day = { y: Int, m: Int, d: Int -> LocalDate.of(y, m, d).toEpochDay() }

    @After
    fun backToEur() = DisplayCurrency.apply("EUR", null, emptyList())

    @Test
    fun textConvertsAtTodaysRateAndKeepsOtherSymbols() {
        // 0.8 EUR per USD -> 1.25 USD per EUR.
        DisplayCurrency.apply("USD", 0.8, listOf(day(2026, 1, 1) to 0.9))
        assertEquals("125.00 $", StringHelper.formatAmountToString(100.0))
        assertEquals("+12.50 $", StringHelper.formatAmountToString(10.0, 2, "€", true))
        assertEquals("5.00 %", StringHelper.formatAmountToString(5.0, 2, "%"))
        assertEquals("0.5 BTC", StringHelper.formatAmountToString(0.5, 6, "BTC"))
        // Already converted (the charts): the display symbol skips a second conversion.
        assertEquals("100.00 $", StringHelper.formatAmountToString(100.0, 2, DisplayCurrency.symbol))
    }

    @Test
    fun noRateKeepsEur() {
        DisplayCurrency.apply("CHF", null, emptyList())
        assertFalse(DisplayCurrency.converting)
        assertEquals("100.00 €", StringHelper.formatAmountToString(100.0))
    }

    @Test
    fun chartBucketsUseTheirOwnDaysRate() {
        DisplayCurrency.apply("GBP", 1.25, listOf(day(2026, 1, 31) to 1.0, day(2026, 2, 28) to 1.25))
        val shown = listOf(ChartPoint("2026-01", 100.0), ChartPoint("2026-02", 100.0), ChartPoint("2025-12", 100.0))
            .inDisplayCurrency()
        assertEquals(100.0, shown[0].value, 1e-9)    // 1.0 EUR/GBP on Jan 31
        assertEquals(80.0, shown[1].value, 1e-9)     // 1.25 EUR/GBP on Feb 28
        assertEquals(100.0, shown[2].value, 1e-9)    // before the data: the first rate
        assertEquals("1.2k £", compactEuro(1_234.0, java.util.Locale.ENGLISH, DisplayCurrency.symbol))
    }

    @Test
    fun eurChartPointsComeBackUnchanged() {
        val points = listOf(ChartPoint("2026-01", 1.0))
        assertSame(points, points.inDisplayCurrency())
    }

    @Test
    fun bucketKeysMapToTheirLastDay() {
        assertEquals(LocalDate.of(2026, 3, 5), bucketEndDay("2026-03-05"))
        assertEquals(LocalDate.of(2026, 3, 5), bucketEndDay("2026-03-05 14:00"))
        assertEquals(LocalDate.of(2026, 1, 4), bucketEndDay("2026-W01"))   // ISO week 1 of 2026: Dec 29 .. Jan 4
        assertEquals(LocalDate.of(2026, 2, 28), bucketEndDay("2026-02"))
        assertEquals(LocalDate.of(2026, 6, 30), bucketEndDay("2026-Q2"))
        assertEquals(LocalDate.of(2026, 12, 31), bucketEndDay("2026"))
        assertEquals(null, bucketEndDay("nope"))
    }
}
