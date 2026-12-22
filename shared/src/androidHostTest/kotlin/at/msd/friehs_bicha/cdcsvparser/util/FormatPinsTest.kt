package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.toJavaYearMonth

/**
 * The text the screens and the core lines get from the shared formatters,
 * pinned against the hand-rolled variants they replace: a shared helper
 * may only take over a site whose output it matches.
 */
class FormatPinsTest {
    private lateinit var saved: Locale

    @Before
    fun setUp() {
        saved = Locale.getDefault()
    }

    @After
    fun tearDown() = Locale.setDefault(saved)

    @Test
    fun oneDecimalPercentMatchesThePlainFormat() {
        for (locale in listOf(Locale.US, Locale.GERMANY)) {
            Locale.setDefault(locale)
            for (v in listOf(0.0, 0.04, 1.26, 12.31, 33.333, 99.96, 100.0)) {
                assertEquals(
                    "$locale $v",
                    String.format(locale, "%.1f %%", v),
                    StringHelper.formatAmountToString(v, 1, "%"),
                )
            }
        }
    }

    @Test
    fun onAnExactTieTheHouseFormatRoundsHalfEven() {
        // String.format rounds half-up: a site using it is not a drop-in
        // for formatAmountToString on ties.
        Locale.setDefault(Locale.US)
        assertEquals("1.2 %", StringHelper.formatAmountToString(1.25, 1, "%"))
        assertEquals("1.3 %", String.format(Locale.US, "%.1f %%", 1.25))
    }

    @Test
    fun monthTitleMatchesTheFormatPatternInEnglishAndGerman() {
        for (locale in listOf(Locale.US, Locale.GERMANY)) {
            for (m in 1..12) {
                val month = YearMonth(2026, m)
                assertEquals(
                    month.toJavaYearMonth().format(DateTimeFormatter.ofPattern("MMMM yyyy", locale)),
                    monthTitle(month, locale.toLanguageTag()),
                )
            }
        }
    }

    @Test
    fun coreLineDecimals() {
        assertEquals("0", LiabilityLine.formatDecimal(0.0))
        assertEquals("0", LiabilityLine.formatDecimal(-5.0))
        assertEquals("1234.5", LiabilityLine.formatDecimal(1234.5))
        assertEquals("0.00000001", LiabilityLine.formatDecimal(1e-8))
        assertEquals("0.3333333333", LiabilityLine.formatDecimal(1.0 / 3.0))

        val day = LocalDate(2024, 3, 1)
        assertEquals("TP;PX-BTC-2024-03-01;PX;BTC;2024-03-01;61234.5", TaxPriceLine("PX", "BTC", day, 61234.5).line())
        assertEquals("TP;FX-USD-2024-03-01;FX;USD;2024-03-01;0.9", TaxPriceLine("FX", "USD", day, 0.9).line())
        assertEquals("TP;PX-X-2024-03-01;PX;X;2024-03-01;3", TaxPriceLine("PX", "X", day, 3.0).line())
    }

    @Test
    fun fireLineNumbers() {
        val line = FireSettings(swrPct = 3.5, expensesMonthly = 2000.0, returnPct = 7.125, inflationPct = 2.0).toLine()
        assertEquals("FI;3.5;2000;-;7.125;15;-;-;2;-;-;-;-", line)
        assertEquals(3.5, FireSettings.parse(line)!!.swrPct, 0.0)
        // Below the 6th decimal: the whole number, not "2." with a dangling dot.
        assertEquals("FI;2;", FireSettings(swrPct = 2.0000001).toLine().substring(0, 5))
    }

    @Test
    fun plainDecimalRoundsAndTrims() {
        assertEquals("2", Converter.plainDecimal(2.0000001, 6))
        assertEquals("7.125", Converter.plainDecimal(7.125, 6))
        assertEquals("0.3333333333", Converter.plainDecimal(1.0 / 3.0, 10))
        assertEquals("0.00000001", Converter.plainDecimal(1e-8, 10))
        assertEquals("-1.5", Converter.plainDecimal(-1.5, 6))
        assertEquals("1234567", Converter.plainDecimal(1234567.0, 6))
        assertEquals("0", Converter.plainDecimal(-0.0, 6))
    }
}
