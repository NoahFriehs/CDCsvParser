package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChartPanelStateTest {

    private fun state(frame: TimeFrame = TimeFrame.DAY) = ChartPanelState(ChartPart.ALL, frame)

    private fun ChartPanelState.select() {
        selectedPoint = ChartPoint("2026-12-01", 1.0)
        overlaySelection = ChartSeries.VALUE to ChartPoint("2026-12-01", 1.0)
    }

    @Test
    fun theViewSurvivesARestart() {
        val s = state()
        s.clickSeries(ChartSeries.PL)
        s.toggleCumulative()
        s.pickPreset(ChartRange.ONE_MONTH)
        val again = ChartPanelState(ChartPart.ALL, TimeFrame.DAY, ChartView.parse(UiPrefs.chartView))
        assertEquals(ChartSeries.PL, again.selectedSeries)
        assertTrue(again.spentCumulative)
        assertEquals(ChartRange.ONE_MONTH, again.range)
        s.toggleAll()
        s.clickSeries(ChartSeries.BONUS)
        s.applyCustomRange(LocalDate(2026, 1, 1) to LocalDate(2026, 2, 1))
        val all = ChartView.parse(UiPrefs.chartView)
        assertTrue(all.all)
        assertFalse(ChartSeries.BONUS in all.visible)
        assertEquals(LocalDate(2026, 1, 1) to LocalDate(2026, 2, 1), all.custom)
        // Nothing stored, or a text of another build: the defaults.
        assertEquals(ChartView(), ChartView.parse(""))
        assertEquals(ChartView(), ChartView.parse("GONE;x;GONE;x;GONE;2026-02-01;2026-01-01"))
        UiPrefs.chartView = ""
    }

    @Test
    fun seriesClickSelectsOutsideAllMode() {
        val s = state()
        s.select()
        s.clickSeries(ChartSeries.PL)
        assertEquals(ChartSeries.PL, s.selectedSeries)
        assertNull(s.selectedPoint)
        assertNull(s.overlaySelection)
    }

    @Test
    fun allModeTogglesVisibilityButKeepsTheLastSeries() {
        val s = state()
        s.toggleAll()
        assertTrue(s.isAll)
        ChartSeries.entries.drop(1).forEach(s::clickSeries)
        assertEquals(setOf(ChartSeries.entries.first()), s.allVisible)
        s.clickSeries(ChartSeries.entries.first())
        assertEquals(setOf(ChartSeries.entries.first()), s.allVisible)
        s.clickSeries(ChartSeries.PL)
        assertTrue(ChartSeries.PL in s.allVisible)
        assertEquals(ChartSeries.VALUE, s.selectedSeries)
    }

    @Test
    fun leavingAllModeResetsVisibility() {
        val s = state()
        s.toggleAll()
        s.clickSeries(ChartSeries.PL)
        s.toggleAll()
        assertFalse(s.isAll)
        assertEquals(ChartSeries.entries.toSet(), s.allVisible)
    }

    @Test
    fun customRangeWinsOverThePresetAndAPresetClearsIt() {
        val s = state()
        s.pickPreset(ChartRange.ONE_YEAR)
        assertEquals(ChartRange.ONE_YEAR.startDate(s.today), s.rangeStart)
        assertNull(s.rangeEnd)
        val custom = LocalDate(2025, 1, 1) to LocalDate(2025, 6, 30)
        s.open(ChartSheet.RANGE)
        s.applyCustomRange(custom)
        assertEquals(custom.first, s.rangeStart)
        assertEquals(custom.second, s.rangeEnd)
        assertNull(s.sheet)
        s.pickPreset(ChartRange.ALL)
        assertNull(s.customRange)
        assertNull(s.rangeEnd)
    }

    @Test
    fun shortPresetsDrawIntradayUnlessTheUserPickedAFrameOrACustomRange() {
        val s = state(TimeFrame.DAY)
        s.pickPreset(ChartRange.ONE_WEEK)
        assertEquals(TimeFrame.MINUTES_15, s.timeFrame)
        s.applyCustomRange(LocalDate(2026, 12, 1) to LocalDate(2026, 12, 7))
        assertEquals(TimeFrame.DAY, s.timeFrame)
        assertEquals(TimeFrame.HOURS_6, state(TimeFrame.HOURS_6).apply { pickPreset(ChartRange.ONE_WEEK) }.timeFrame)
    }

    @Test
    fun oneSheetAtATime() {
        val s = state()
        s.open(ChartSheet.OPTIONS)
        s.open(ChartSheet.VALUES)
        assertEquals(ChartSheet.VALUES, s.sheet)
        s.close()
        assertNull(s.sheet)
    }

    @Test
    fun theLastOfferedSeriesStaysOnWhenOthersAreNotOffered() {
        val s = state()
        val offered = ChartSeries.entries - ChartSeries.SPENT
        s.toggleAll()
        offered.drop(1).forEach { s.clickSeries(it, offered) }
        s.clickSeries(offered.first(), offered)
        assertTrue(offered.first() in s.allVisible)
    }

    @Test
    fun aCustomRangeDropsTheTouchedPointOfEveryMode() {
        val s = state()
        s.overlaySelection = ChartSeries.PL to ChartPoint("2026-01-01", 1.0)
        s.applyCustomRange(null)
        assertNull(s.overlaySelection)
    }
}
