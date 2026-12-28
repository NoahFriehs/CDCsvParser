package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.autoIntradayFrame
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 1W / 1M draw intraday by themselves; the saved interval is never touched. */
class AutoIntradayFrameTest {

    @Test
    fun shortRangesDrawIntradayOverADailyInterval() {
        assertEquals(TimeFrame.MINUTES_15, autoIntradayFrame(TimeFrame.DAY, ChartRange.ONE_WEEK, customRange = false))
        assertEquals(TimeFrame.HOURS_6, autoIntradayFrame(TimeFrame.WEEK, ChartRange.ONE_MONTH, customRange = false))
        assertNull(autoIntradayFrame(TimeFrame.DAY, ChartRange.THREE_MONTHS, customRange = false))
        assertNull(autoIntradayFrame(TimeFrame.DAY, ChartRange.ALL, customRange = false))
    }

    @Test
    fun anIntradayPickOrACustomRangeWins() {
        assertNull(autoIntradayFrame(TimeFrame.HOURS_6, ChartRange.ONE_WEEK, customRange = false))
        assertNull(autoIntradayFrame(TimeFrame.MINUTES_15, ChartRange.ONE_MONTH, customRange = false))
        assertNull(autoIntradayFrame(TimeFrame.DAY, ChartRange.ONE_WEEK, customRange = true))
    }
}
