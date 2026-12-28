package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.FireSource
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.ageNeedsBirthYear
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.fireChartSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.fireSettingsFrom
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.fireStopFrom
import kotlin.math.pow
import kotlinx.datetime.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The thin JVM mirror of the core's FIRE lines (the math is core-side): the
 * FI settings line both ways, the query result, the dialog's range check and
 * the chart's month axis.
 */
class FireLinesTest {

    private val coreOutput = listOf(
        "FI;4;-;-;7.1;15;1990;60;2;-;-;-;-",
        "FN;241300;23480;AUTO;12;587000;0.4110732538;1650;AUTO;131;2037-02",
        "CO;36;60;181000;1;0",
        "PJ;1;273000;250000;272000;296000;0",
        "PJ;5;420000;350000;415000;490000;0.02",
        "AH;2025-11;230000",
        "AH;2025-12;241000",
    )

    @Test
    fun settingsLineRoundTrips() {
        val s = FireSettings(swrPct = 3.5, expensesMonthly = 2000.0, returnPct = -1.5, volatilityPct = 0.0, birthYear = 1990, retireAge = 60)
        assertEquals("FI;3.5;2000;-;-1.5;0;1990;60;2;-;-;-;-", s.toLine())
        assertEquals(s, FireSettings.parse(s.toLine()))
        assertEquals("FI;4;-;-;7.1;15;-;-;2;-;-;-;-", FireSettings().toLine())
        val phase = s.copy(inflationPct = 3.5, pensionMonthly = 1200.0, pensionAge = 67, endAge = 95, stopMonth = YearMonth(2040, 6))
        assertEquals("FI;3.5;2000;-;-1.5;0;1990;60;3.5;1200;67;95;2040-06", phase.toLine())
        assertEquals(phase, FireSettings.parse(phase.toLine()))
        val byAge = s.copy(stopAge = 55)
        assertEquals("FI;3.5;2000;-;-1.5;0;1990;60;2;-;-;-;55", byAge.toLine())
        assertEquals(byAge, FireSettings.parse(byAge.toLine()))
        assertNull(FireSettings.parse("FI;4;x;-;5;15;-;-;2;-;-;-;-"))
        assertNull(FireSettings.parse("FI;4;-;-;5;15;-;-;2;-;-;-;2040-13"))
        // The core always answers with the long line; the older shape is not read here.
        assertNull(FireSettings.parse("FI;4;-;-;5;15;-;-"))
        assertNull(FireSettings.parse("G;4;-;-;5;15;-;-;2;-;-;-;-"))
    }

    @Test
    fun flatSavingRoundTrips() {
        val flat = FireSettings(savingsMonthly = 500.0, savingsIndexed = false)
        assertEquals("FI;4;-;500;7.1;15;-;-;2;-;-;-;-;flat", flat.toLine())
        assertEquals(flat, FireSettings.parse(flat.toLine()))
        assertEquals(FireSettings(), FireSettings.parse("FI;4;-;-;7.1;15;-;-;2;-;-;-;-;indexed"))
        assertNull(FireSettings.parse("FI;4;-;-;7.1;15;-;-;2;-;-;-;-;x"))
        assertEquals(false, fireSettingsFrom("", "500", "4", "7.1", "15", "", "", currentYear = 2026, savingsIndexed = false)?.savingsIndexed)
    }

    @Test
    fun futureEurosDateEveryFigure() {
        val fire = FireOverview.parse(
            listOf("FI;4;-;-;7.1;15;1990;60;2;1000;67;-;-") + coreOutput.drop(1) +
                listOf("WD;2037-02;11480;2057-01;forever;-;0.9;2090-03"),
        )!!
        val now = YearMonth(2026, 1)
        val today = fire.shown(now, future = false)
        assertEquals(FireOverview.Dated(587000.0, null), today.fireNumber)
        assertEquals(FireOverview.Dated(1000.0, null), today.pension)
        val future = fire.shown(now, future = true)
        // The FIRE number and the expenses in the euros of the FIRE month (2037-02, 133 months on).
        val grown = 1.02.pow(133 / 12.0)
        assertEquals(YearMonth(2037, 2), future.fireNumber!!.month)
        assertEquals(587000.0 * grown, future.fireNumber!!.eur, 1e-6)
        assertEquals(23480.0 * grown, future.expensesYear!!.eur, 1e-6)
        assertEquals(YearMonth(2037, 2), future.expensesYear!!.month)
        // The pension from its start, the withdrawal at the stop.
        assertEquals(FireOverview.Dated(1000.0 * 1.02.pow(372 / 12.0), YearMonth(2057, 1)), future.pension)
        assertEquals(FireOverview.Dated(11480.0 * grown, YearMonth(2037, 2)), future.withdrawYear)
    }

    @Test
    fun futureEurosReachTheSavingThatRisesWithInflation() {
        val now = YearMonth(2026, 1)
        fun fire(growth: String) = FireOverview.parse(
            listOf("FI;4;-;-;7.1;15;1990;60;2;-;-;-;-$growth") + coreOutput.drop(1) +
                listOf("WD;2037-02;11480;-;forever;-;0.9;2090-03"),
        )!!
        val indexed = fire("")
        val today = indexed.savingsMonthEur!!
        assertEquals(FireOverview.Dated(today, null), indexed.shown(now, future = false).savingsMonth)
        assertEquals(
            FireOverview.Dated(today * 1.02.pow(133 / 12.0), YearMonth(2037, 2)),
            indexed.shown(now, future = true).savingsMonth,
        )
        // A flat saving is the same amount in every month's euros.
        assertEquals(FireOverview.Dated(today, null), fire(";flat").shown(now, future = true).savingsMonth)
    }

    @Test
    fun futureEurosWithoutAFireMonthUseTheStop() {
        // Out of reach (no FIRE month), but the saving stops in 2037-02.
        val fire = FireOverview.parse(
            coreOutput.map { if (it.startsWith("FN;")) it.split(';').dropLast(2).joinToString(";") + ";-;-" else it } +
                listOf("WD;2037-02;11480;-;318;2063-08;0.4;2090-03"),
        )!!
        val future = fire.shown(YearMonth(2026, 1), future = true)
        assertEquals(YearMonth(2037, 2), future.fireNumber!!.month)
        assertEquals(YearMonth(2037, 2), future.expensesYear!!.month)
    }

    @Test
    fun futureChartKeepsTheTargetAndTheRecordedHistory() {
        val fire = FireOverview.parse(coreOutput)!!
        val future = fireChartSeries(fire, YearMonth(2026, 1), nominal = true)
        // The core's history is in today's euros: future euros show it as recorded.
        assertEquals(230000.0 / 1.02.pow(2 / 12.0), future.history[0].second, 1e-6)
        assertEquals(listOf(2f, 14f, 62f), future.targetRising.map { it.first })
        assertEquals(587000.0, future.targetRising[0].second, 1e-6)
        assertEquals(587000.0 * 1.02.pow(5.0), future.targetRising[2].second, 1e-6)
        assertEquals(emptyList<Pair<Float, Double>>(), fireChartSeries(fire, YearMonth(2026, 1)).targetRising)
    }

    @Test
    fun parsesTheWithdrawalPhaseAndTheCoastDate() {
        val lines = coreOutput + listOf(
            "CD;2031-04",
            "WD;2037-02;23480;2057-01;318;2063-08;0.84;2090-03",
            "WP;1;273000;250000;272000;296000;1",
            "WP;12;600000;500000;590000;700000;0.99",
        )
        val fire = FireOverview.parse(lines)!!
        assertEquals(FireOverview.CoastDate.At(YearMonth(2031, 4)), fire.coastDate)
        assertEquals(
            FireOverview.Withdrawal(
                YearMonth(2037, 2), 23480.0, YearMonth(2057, 1), 318, YearMonth(2063, 8), 0.84, YearMonth(2090, 3),
            ),
            fire.withdrawal,
        )
        assertEquals(listOf(1, 12), fire.phase.map { it.year })
        assertEquals(0.99, fire.phase[1].probability!!, 0.0)
        // Forever, no pension, coast now / never.
        val forever = FireOverview.parse(coreOutput + listOf("CD;now", "WD;2037-02;0;-;forever;-;1;2090-03"))!!
        assertEquals(FireOverview.CoastDate.Now, forever.coastDate)
        assertNull(forever.withdrawal!!.lastsMonths)
        assertNull(forever.withdrawal!!.pensionFrom)
        assertEquals(FireOverview.CoastDate.Never, FireOverview.parse(coreOutput + "CD;-")!!.coastDate)
        // A drifted WD line is no phase; WP lines without one are ignored.
        val drifted = FireOverview.parse(coreOutput + listOf("WD;2037-02;0;-;forever;-;1", "WP;1;1;1;1;1;1"))!!
        assertNull(drifted.withdrawal)
        assertEquals(emptyList<FireOverview.ProjectionYear>(), drifted.phase)
        // Future euros: 2 % a year compounds from now.
        assertEquals(1020.0, fire.nominal(1000.0, YearMonth(2027, 1), YearMonth(2026, 1)), 1e-9)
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
        assertEquals(YearMonth(2037, 2), fire.fireMonth)
        assertEquals(FireOverview.Coast(36, 60, 181000.0, true, 0.0), fire.coast)
        assertEquals(2, fire.projection.size)
        assertEquals(0.02, fire.probabilityWithin(5)!!, 0.0)
        assertNull(fire.probabilityWithin(10))
        assertEquals(listOf(YearMonth(2025, 11) to 230000.0, YearMonth(2025, 12) to 241000.0), fire.history)
    }

    @Test
    fun readsTheMeasuredSource() {
        val fire = FireOverview.parse(
            listOf("FI;4;-;-;7.1;15;-;-;2;-;-;-;-", "FN;100;34641;MEASURED;12;866025;0.0001;1879.91;MEASURED;300;2051-12"),
        )!!
        assertEquals(FireSource.MEASURED, fire.expensesSource)
        assertEquals(FireSource.MEASURED, fire.savingsSource)
    }

    @Test
    fun noFireNumberStaysNull() {
        val fire = FireOverview.parse(listOf("FI;4;-;-;7.1;15;-;-;2;-;-;-;-", "FN;100;-;NONE;0;-;-;-;NONE;-;-", "PJ;1;100;100;100;100;-"))!!
        assertNull(fire.fireNumberEur)
        assertNull(fire.progress)
        assertNull(fire.months)
        assertNull(fire.fireMonth)
        assertNull(fire.coast)
        assertNull(fire.probabilityWithin(1))
        assertEquals(FireSource.NONE, fire.savingsSource)
        // No core (no lines) or a drifted FN line: nothing to show.
        assertNull(FireOverview.parse(emptyList()))
        assertNull(FireOverview.parse(listOf("FI;4;-;-;7.1;15;-;-;2;-;-;-;-", "FN;100")))
    }

    @Test
    fun coastCarriesTheMonthlySavingNeeded() {
        val base = listOf("FI;4;-;-;7.1;15;1990;60;2;-;-;-;-", "FN;10000;2400;AUTO;12;60000;0.17;-;NONE;-;-")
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
        assertEquals(FireSettings(), fireSettingsFrom("", "", "4", "7,1", "15", "", "", currentYear = 2026))
        assertEquals(
            FireSettings(returnPct = 6.0, birthYear = 1990, inflationPct = 2.5, pensionMonthly = 900.0, pensionAge = 65, endAge = 95, stopMonth = YearMonth(2040, 6)),
            fireSettingsFrom("", "", "4", "6", "15", "1990", "", 2026, "2,5", "900", "65", "95", "06/2040"),
        )
        // A 0 pension is none; the stop as an age.
        assertEquals(
            FireSettings(birthYear = 1990, stopAge = 55),
            fireSettingsFrom("", "", "4", "7.1", "15", "1990", "", 2026, "2", "0", "", "", "55"),
        )
        assertNull(fireSettingsFrom("", "", "4", "26", "15", "", "", currentYear = 2026))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "", "", 2026, inflation = "21"))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "", "", 2026, endAge = "45"))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "", "", 2026, pensionAge = "20"))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "", "", 2026, stop = "2040-13"))
        assertNull(fireSettingsFrom("", "", "0", "5", "15", "", "", currentYear = 2026))
        assertNull(fireSettingsFrom("-5", "", "4", "5", "15", "", "", currentYear = 2026))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "2030", "", currentYear = 2026))
        assertNull(fireSettingsFrom("", "", "4", "5", "15", "", "20", currentYear = 2026))
    }

    @Test
    fun chartPutsHistoryAndProjectionOnOneMonthAxis() {
        val fire = FireOverview.parse(coreOutput)!!
        val series = fireChartSeries(fire, YearMonth(2026, 1))
        assertEquals(YearMonth(2025, 11), series.start)
        assertEquals(listOf(0f to 230000.0, 1f to 241000.0), series.history)
        // Today (2 months in) at the investable value, then 1 and 5 years on.
        assertEquals(listOf(2f to 241300.0, 14f to 273000.0, 62f to 420000.0), series.expected)
        assertEquals(listOf(2f to 241300.0, 14f to 250000.0, 62f to 350000.0), series.p10)
        assertEquals(587000.0, series.target!!, 0.0)
        assertEquals(emptyList<Pair<Float, Double>>(), series.afterExpected)
    }

    @Test
    fun chartSplitsThePhasePathAtTheStop() {
        val fire = FireOverview.parse(
            coreOutput + listOf(
                "WD;2028-01;20000;-;forever;-;1;2040-01",
                "WP;1;273000;250000;272000;296000;1",
                "WP;2;300000;260000;290000;320000;1",
                "WP;3;290000;240000;280000;330000;1",
            ),
        )!!
        val series = fireChartSeries(fire, YearMonth(2026, 1))
        // x: 2026-01 = 2; the stop 2028-01 = 26 is the joint point of both parts.
        assertEquals(listOf(2f to 241300.0, 14f to 273000.0, 26f to 300000.0), series.expected)
        assertEquals(listOf(26f to 300000.0, 38f to 290000.0), series.afterExpected)
        assertEquals(listOf(26f to 260000.0, 38f to 240000.0), series.afterP10)
        // Future euros: the projected points grow by the inflation, the history and today stay, no target line.
        val future = fireChartSeries(fire, YearMonth(2026, 1), nominal = true)
        assertEquals(273000.0 * 1.02, future.expected[1].second, 1e-6)
        assertEquals(241300.0, future.expected[0].second, 0.0)
        assertNull(future.target)
    }

    @Test
    fun stopFieldTakesAMonthOrAnAge() {
        assertEquals(null to null, fireStopFrom(" "))
        assertEquals(null to 55, fireStopFrom("55"))
        assertEquals(YearMonth(2040, 6) to null, fireStopFrom("2040-06"))
        assertEquals(YearMonth(2040, 6) to null, fireStopFrom("6.2040"))
        assertEquals(YearMonth(2040, 6) to null, fireStopFrom("06/2040"))
        assertNull(fireStopFrom("20"))
        assertNull(fireStopFrom("2040-13"))
        assertNull(fireStopFrom("June 2040"))
    }

    /** The core drops an age it cannot place: the plan would silently stand for another one. */
    @Test
    fun anAgeNeedsTheBirthYear() {
        fun settings(birth: String, pensionAge: String = "", endAge: String = "", stop: String = "") =
            fireSettingsFrom("", "", "4", "6", "15", birth, "", 2026, "2", "900", pensionAge, endAge, stop)
        for (ages in listOf(listOf("67", "", ""), listOf("", "95", ""), listOf("", "", "45"))) {
            val (pensionAge, endAge, stop) = ages
            assertNull(settings("", pensionAge, endAge, stop), "$ages")
            assertTrue(ageNeedsBirthYear("", pensionAge, endAge, stop), "$ages")
            assertTrue(settings("1986", pensionAge, endAge, stop) != null, "$ages")
        }
        // A month stands without it.
        assertTrue(settings("", stop = "2040-06") != null)
        assertTrue(!ageNeedsBirthYear("", "", "", "2040-06"))
    }
}
