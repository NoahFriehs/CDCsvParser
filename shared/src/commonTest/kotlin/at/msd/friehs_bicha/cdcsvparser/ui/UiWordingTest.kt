package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_help_open_only
import at.msd.friehs_bicha.cdcsvparser.shared.resources.needs_kept_data
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.changeFigure
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.alertsHelp
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.resultRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.returnText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Figures that could be read as something else say what they are. */
class UiWordingTest {

    @Test
    fun aGainBesideANegativeReturnNamesTheReturn() {
        val percent = StringHelper.formatTrendPercent(-0.1269)
        assertEquals("+3.377,01 € · TWR $percent", changeFigure(ChartSeries.VALUE, "+3.377,01 €", -0.1269))
        assertEquals("+3.377,01 € · TWR $percent", changeFigure(ChartSeries.PL, "+3.377,01 €", -0.1269))
    }

    @Test
    fun aPlainShareIsNoReturn() {
        val percent = StringHelper.formatTrendPercent(0.05)
        assertEquals("+10,00 € ($percent)", changeFigure(ChartSeries.NET_WORTH, "+10,00 €", 0.05))
        assertEquals("+10,00 €", changeFigure(ChartSeries.VALUE, "+10,00 €", null))
    }

    @Test
    fun aTotalReturnCarriesItsYearlyRate() {
        val total = StringHelper.formatTrendPercent(0.8786)
        val yearly = StringHelper.formatTrendPercent(0.118)
        assertEquals("$total ($yearly p. a.)", returnText(0.8786, 0.118, "p. a."))
        assertEquals(total, returnText(0.8786, null, "p. a."))
        assertNull(returnText(null, 0.118, "p. a."))
    }

    @Test
    fun onlyTheResultIsColoured() {
        val line = "Investiert 10,00 € · 10,00 €"
        assertEquals("10,00 €", line.substring(resultRange(line, "10,00 €")!!))
        assertEquals(21, resultRange(line, "10,00 €")!!.first)
        assertNull(resultRange(line, "x"))
    }

    @Test
    fun alertsPromiseOnlyTheChecksThatRun() {
        assertEquals(Res.string.alerts_help, alertsHelp(keepsData = true, closedChecks = true))
        assertEquals(Res.string.alerts_help_open_only, alertsHelp(keepsData = true, closedChecks = false))
        assertEquals(Res.string.needs_kept_data, alertsHelp(keepsData = false, closedChecks = false))
    }
}
