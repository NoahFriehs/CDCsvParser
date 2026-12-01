package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.FireSource
import at.msd.friehs_bicha.cdcsvparser.ui.compose.fireChartSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.fireSettingsFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.YearMonth

/**
 * The thin JVM mirror of the core's FIRE lines (the math is core-side): the
 * FI settings line both ways, the query result, the dialog's range check and
 * the chart's month axis.
 */
class FireLinesTest {

    private val coreOutput = listOf(
        "FI;4;-;-;5;15;1990;60",
        "FN;241300;23480;AUTO;12;587000;0.4110732538;1650;AUTO;131;2037-02",
        "CO;36;60;181000;1;0",
        "PJ;1;273000;250000;272000;296000;0",
        "PJ;5;420000;350000;415000;490000;0.02",
        "AH;2025-11;230000",
        "AH;2025-12;241000",
    )

    @Test
    fun settingsLineRoundTrips() {
        val s = FireSettings(swrPct = 3.5, expensesMonthly = 2000.0, realReturnPct = -1.5, volatilityPct = 0.0, birthYear = 1990, retireAge = 60)
        assertEquals("FI;3.5;2000;-;-1.5;0;1990;60", s.toLine())
        assertEquals(s, FireSettings.parse(s.toLine()))
        assertEquals("FI;4;-;-;5;15;-;-", FireSettings().toLine())
        assertNull(FireSettings.parse("FI;4;x;-;5;15;-;-"))
        assertNull(FireSettings.parse("FI;4;-;-;5;15;-"))
        assertNull(FireSettings.parse("G;4;-;-;5;15;-;-"))
    }

    @Test
    fun parsesTheQueryResult() {
        val fire = FireOverview.parse(coreOutput)!!
        assertEquals(1990, fire.settings.birthYear)
        assertEquals(241300.0, fire.investableEur, 0.0)
        assertEquals(23480.0, fire.expensesYearEur!!, 0.0)
        assertEquals(FireSource.AUTO, fire.expensesSource)
        assertEquals(12, fire.expenseMonths)
        assertEquals(587000.0, fire.fireNumberEur!!, 0.0)
        assertEquals(131, fire.months)
        assertEquals(YearMonth.of(2037, 2), fire.fireMonth)
        assertEquals(FireOverview.Coast(36, 60, 181000.0, true, 0.0), fire.coast)
        assertEquals(2, fire.projection.size)
        assertEquals(0.02, fire.probabilityWithin(5)!!, 0.0)
        assertNull(fire.probabilityWithin(10))
        assertEquals(listOf(YearMonth.of(2025, 11) to 230000.0, YearMonth.of(2025, 12) to 241000.0), fire.history)
    }

    @Test
    fun noFireNumberStaysNull() {
        val fire = FireOverview.parse(listOf("FI;4;-;-;5;15;-;-", "FN;100;-;NONE;0;-;-;-;NONE;-;-", "PJ;1;100;100;100;100;-"))!!
        assertNull(fire.fireNumberEur)
        assertNull(fire.progress)
        assertNull(fire.months)
        assertNull(fire.fireMonth)
        assertNull(fire.coast)
        assertNull(fire.probabilityWithin(1))
        assertEquals(FireSource.NONE, fire.savingsSource)
        // No core (no lines) or a drifted FN line: nothing to show.
        assertNull(FireOverview.parse(emptyList()))
        assertNull(FireOverview.parse(listOf("FI;4;-;-;5;15;-;-", "FN;100")))
    }

    @Test
    fun coastCarriesTheMonthlySavingNeeded() {
        val base = listOf("FI;4;-;-;5;15;1990;60", "FN;10000;2400;AUTO;12;60000;0.17;-;NONE;-;-")
        assertEquals(50.81, FireOverview.parse(base + "CO;36;60;18604.07;0;50.81")!!.coast!!.monthlyNeededEur!!, 0.0)
        // The retire age has passed: no monthly figure.
        assertNull(FireOverview.parse(base + "CO;70;60;60000;0;-")!!.coast!!.monthlyNeededEur)
        // The pre-rate line shape is not read as a coast line.
        assertNull(FireOverview.parse(base + "CO;36;60;18604.07;0")!!.coast)
    }

    @Test
    fun dialogChecksTheCoreRanges() {
        assertEquals(
            FireSettings(3.5, 2000.0, null, -1.0, 12.0, 1990, 60),
            fireSettingsFrom("2000", "", "3,5", "-1", "12", "1990", "60", currentYear = 2026),
        )
        assertEquals(FireSettings(), fireSettingsFrom("", "", "4", "5", "15", "", "", currentYear = 2026))
        assertNull(fireSettingsFrom("", "", "0", "5", "15", "", "", currentYear = 2026))
        assertNull(fireSettingsFrom("", "", "4", "25", "15", "", "", currentYear = 2026))
        assertNull(fireSettingsFrom("-5", "", "4", "5", "15", "", "", currentYear = 2026))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "2030", "", currentYear = 2026))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "", "20", currentYear = 2026))
    }

    @Test
    fun chartPutsHistoryAndProjectionOnOneMonthAxis() {
        val fire = FireOverview.parse(coreOutput)!!
        val series = fireChartSeries(fire, YearMonth.of(2026, 1))
        assertEquals(YearMonth.of(2025, 11), series.start)
        assertEquals(listOf(0f to 230000.0, 1f to 241000.0), series.history)
        // Today (2 months in) at the investable value, then 1 and 5 years on.
        assertEquals(listOf(2f to 241300.0, 14f to 273000.0, 62f to 420000.0), series.expected)
        assertEquals(listOf(2f to 241300.0, 14f to 250000.0, 62f to 350000.0), series.p10)
        assertEquals(587000.0, series.target!!, 0.0)
    }
}
