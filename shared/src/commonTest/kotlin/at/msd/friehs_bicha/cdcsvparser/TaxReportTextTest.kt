package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.saleText
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertTrue

class TaxReportTextTest {

    @Test
    fun aPrintedSaleNamesItsDayInTheLocale() {
        fun line(tag: String) = saleText(LocalDate(2025, 8, 20), "BTC", "0.01", 1500.0, 1000.0, tag)
        assertTrue(line("de-DE").startsWith("20.08.2025  BTC 0.01  ("), line("de-DE"))
        assertTrue(line("en-US").startsWith("Aug 20, 2025  BTC 0.01  ("), line("en-US"))
    }
}
