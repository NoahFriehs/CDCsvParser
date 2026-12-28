package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.YRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.compactEuro
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.widestAxisLabel
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PrivacyTest {

    @AfterTest
    fun reset() = Privacy.set(false)

    @Test
    fun amountsAndQuantitiesAreMaskedPercentagesStay() {
        Privacy.set(true)
        assertEquals(Privacy.MASK, StringHelper.formatAmountToString(1234.5))
        assertEquals(Privacy.MASK, StringHelper.formatAmountToString(0.25, 8, "BTC"))
        assertEquals("+12.50 %", StringHelper.formatAmountToString(12.5, 2, "%", true))
        assertEquals(Privacy.MASK, compactEuro(1200.0, "en-US"))
        assertEquals(Privacy.MASK, Privacy.mask("0.5"))
    }

    @Test
    fun notificationTextKeepsTheFigure() {
        Privacy.set(true)
        assertEquals("1,234.50 €", StringHelper.formatAmountToString(1234.5, respectPrivacy = false))
    }

    @Test
    fun offShowsEverything() {
        assertEquals("1,234.50 €", StringHelper.formatAmountToString(1234.5))
        assertEquals("1.2k €", compactEuro(1200.0, "en-US"))
        assertEquals("0.5", Privacy.mask("0.5"))
    }

    @Test
    fun theChartAxisKeepsItsWidthWhenMasked() {
        val range = YRange.of(-200.0, 12_400.0, lines = 6)
        val shown = widestAxisLabel(range, "en-US", "€")
        assertEquals("-2.5k €", shown)
        Privacy.set(true)
        assertEquals(shown, widestAxisLabel(range, "en-US", "€"))
    }

    @Test
    fun figuresInsideADescriptionAreMasked() {
        val m = Privacy.MASK
        val cases = mapOf(
            "Buy trade IE0003XJA0J9 Amundi Prime ACWI, quantity: 1234.56789" to "Buy trade IE0003XJA0J9 Amundi Prime ACWI, quantity: $m",
            "Kauf IE0003XJA0J9 Fonds, Menge: 1.000" to "Kauf IE0003XJA0J9 Fonds, Menge: $m",
            "Sparplan 12 Stück Core S&P 500" to "Sparplan $m Stück Core S&P 500",
            "Miete 850,00 EUR" to "Miete $m EUR",
            "Korrektur -12,50" to "Korrektur $m",
            "EUR -1.250,00" to "EUR $m",
            "Miete 850,- EUR" to "Miete $m EUR",
            "Miete 1 234,56 EUR" to "Miete $m EUR",
            "Rechnung 2024-0815 vom 01.02.2026" to "Rechnung 2024-0815 vom 01.02.2026",
            "Fee € 1" to "Fee € $m",
            "Rechnung 1.234,56 vom 16.07.2025" to "Rechnung $m vom 16.07.2025",
            // Names, codes and dates are no figures.
            "AT61 1904 3002 3457 3201 Rate 12" to "AT61 1904 3002 3457 3201 Rate 12",
            "iShares Core Euro Stoxx 50" to "iShares Core Euro Stoxx 50",
        )
        cases.keys.forEach { assertEquals(it, Privacy.maskFigures(it)) }
        Privacy.set(true)
        cases.forEach { (shown, masked) -> assertEquals(masked, Privacy.maskFigures(shown)) }
    }
}
