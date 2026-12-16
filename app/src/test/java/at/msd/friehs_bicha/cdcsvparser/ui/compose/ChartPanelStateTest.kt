package at.msd.friehs_bicha.cdcsvparser.ui.compose

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartPanelStateTest {

    private fun state(frame: TimeFrame = TimeFrame.DAY) = ChartPanelState(ChartPart.ALL, frame)

    private fun ChartPanelState.select() {
        selectedPoint = ChartPoint("2026-12-01", 1.0)
        overlaySelection = ChartSeries.VALUE to ChartPoint("2026-12-01", 1.0)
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
        val custom = LocalDate.of(2025, 1, 1) to LocalDate.of(2025, 6, 30)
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
        s.applyCustomRange(LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 7))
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
}
