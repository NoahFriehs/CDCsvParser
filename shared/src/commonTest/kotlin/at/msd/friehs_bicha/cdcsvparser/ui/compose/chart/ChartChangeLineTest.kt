package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class ChartChangeLineTest {

    private val first = LocalDate(2026, 1, 1)

    /** One point per day from the 1st of January: 100, 101, 102 ... */
    private val days = (0L..80L).map { ChartPoint(first.plusDays(it).toString(), 100.0 + it) }

    @Test
    fun theRangeStartsAtTheCloseBeforeItOnEveryInterval() {
        val start = LocalDate(2026, 2, 1)
        // The last bucket of a day, week, month, quarter and year chart, all holding the last day.
        for (endKey in listOf("2026-03-22", "2026-W12", "2026-03", "2026-Q1", "2026")) {
            val (points, _) = changeLine(days to 0, start, endKey, zeroBefore = true)
            assertEquals("2026-01-31", points.first().key, endKey)
            assertEquals("2026-03-22", points.last().key, endKey)
            assertEquals(50.0, ChartRangeChange.of(ChartSeries.NET_WORTH, points)!!.amount, 1e-9, endKey)
        }
    }

    @Test
    fun aTouchedBucketEndsTheChangeWithItsLastDay() {
        assertEquals("2026-02-28", changeLine(days to 0, first, "2026-02", zeroBefore = true).first.last().key)
    }

    @Test
    fun beforeTheFirstDayThereWasNothing() {
        for (start in listOf(null, first, LocalDate(2025, 6, 1))) {
            val (points, estimated) = changeLine(days to 3, start, "2026-03-22", zeroBefore = true)
            assertEquals(ChartPoint("2025-12-31", 0.0), points.first())
            assertEquals(4, estimated)   // the zero before an estimate is no start either
        }
        // Net worth before the data is unknown, not 0.
        assertEquals("2026-01-01", changeLine(days to 0, null, "2026-03-22", zeroBefore = false).first.first().key)
    }

    @Test
    fun theFirstPaymentIsPartOfTheMoneyPutIn() {
        val flow = listOf(ChartPoint("2026-01-01", 500.0), ChartPoint("2026-01-02", 0.0), ChartPoint("2026-01-03", 20.0))
        val (points, _) = changeLine(flow to 0, null, "2026-01", zeroBefore = true)
        assertEquals(520.0, ChartRangeChange.of(ChartSeries.INVESTED, points, spentCumulative = false)!!.amount, 1e-9)
    }

    @Test
    fun aTouchedSlotStandsForItsDay() {
        val slot = ChartPoint("2026-03-20T06:00", 7.0)
        val (points, _) = changeLine(days to 0, LocalDate(2026, 3, 16), slot.key, zeroBefore = true, slot = slot)
        assertEquals("2026-03-15", points.first().key)
        assertEquals(slot, points.last())
        assertEquals("2026-03-19", points[points.size - 2].key)
    }
}
