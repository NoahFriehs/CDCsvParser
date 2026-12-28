package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartBenchmark
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.compactEuro
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.windowKeyOf
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.windowedSpentFlow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.netWorthSeries
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a chart draws or labels must be what was there. */
class ChartHonestyTest {

    private val slot = 900L

    /** A range that ended on the 10th shows no payment of the 20th. */
    @Test
    fun aPaymentAfterTheRangesEndIsNotInTheRange() {
        val start = 1_760_000_400L
        val end = start + 4 * slot
        val inside = ChartPoint(windowKeyOf(start + slot), 100.0)
        val after = ChartPoint(windowKeyOf(end + slot), 250.0)
        val line = windowedSpentFlow(listOf(inside, after), start, end, slot)
        assertEquals(listOf(inside), line.filter { it.value != 0.0 })
        // A slot without a payment is a real 0, no gap to draw a line across.
        assertEquals((end - start) / slot, line.size.toLong())
        // Only one after it: the flat line, as without any payment.
        assertTrue(windowedSpentFlow(listOf(after), start, end, slot).all { it.value == 0.0 })
    }

    /** 14,020 to 14,190 in steps of 50: five labels, five different ones. */
    @Test
    fun axisLabelsOfANarrowRangeDiffer() {
        val labels = listOf(14_000.0, 14_050.0, 14_100.0, 14_150.0, 14_200.0).map { compactEuro(it, "en", respectPrivacy = false, step = 50.0) }
        assertEquals(labels.size, labels.toSet().size, "$labels")
        assertEquals("14.05k €", labels[1])
        assertEquals("10010 €", compactEuro(10_010.0, "en", respectPrivacy = false, step = 10.0))
        assertEquals("2.5 €", compactEuro(2.5, "en", respectPrivacy = false, step = 2.5))
        // A wide range keeps the short form.
        assertEquals("1.2k €", compactEuro(1_200.0, "en", respectPrivacy = false, step = 200.0))
    }

    /** 1,000 paid, valued 5,000 by a back-filled price: the benchmark must not start with 5,000. */
    @Test
    fun theBenchmarkStartsAfterTheEstimatedBuckets() {
        val values = listOf(ChartPoint("2026-01-01", 5000.0), ChartPoint("2026-01-02", 1100.0), ChartPoint("2026-01-03", 1210.0))
        val daily = (1..3).map { LocalDate(2026, 1, it).toEpochDays() to 100.0 + it * 10 }
        val line = ChartBenchmark.line(values, daily, TimeFrame.DAY, estimatedCount = 1)
        assertNull(line[0])
        assertEquals(1100.0, line[1]!!, 1e-9)
        assertEquals(1100.0 * 130.0 / 120.0, line[2]!!, 1e-9)
        assertEquals(130.0 / 120.0 - 1.0, ChartBenchmark.change(values to 1, daily)!!, 1e-9)
    }

    /** The same buckets the portfolio's value draws dashed are no fact in the net-worth line either. */
    @Test
    fun theNetWorthLineKeepsTheEstimatedBuckets() {
        val value = (1..4).map { ChartPoint("2026-01-0$it", 100.0 * it) }
        val line = netWorthSeries(
            value, emptyList(), emptyList(), emptyList(), sheetEmpty = true, frame = TimeFrame.DAY, today = LocalDate(2026, 1, 4),
            estimatedValue = 2,
        )
        assertEquals(2, line.estimatedCount)
        assertEquals(0, line.withoutSheetCount)
    }
}
