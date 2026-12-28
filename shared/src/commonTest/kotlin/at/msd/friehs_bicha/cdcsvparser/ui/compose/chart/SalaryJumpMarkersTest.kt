package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class SalaryJumpMarkersTest {

    private fun jump(day: String, before: Double, after: Double) = FlowLines.Jump("employer", LocalDate.parse(day), before, after)

    @Test
    fun aJumpMarksItsBucket() {
        val months = listOf("2025-01", "2025-02", "2025-03", "2025-04").map { ChartPoint(it, 1.0) }
        assertEquals(
            listOf(2 to 5, 3 to -10),
            salaryJumpMarkers(months, listOf(jump("2025-04-02", 3150.0, 2835.0), jump("2025-03-03", 3000.0, 3150.0)), TimeFrame.MONTH),
        )
    }

    @Test
    fun outsideTheShownBucketsOrIntradayNothing() {
        val days = listOf(ChartPoint("2025-04-01", 1.0), ChartPoint("2025-04-02", 1.0))
        assertEquals(emptyList<Pair<Int, Int>>(), salaryJumpMarkers(days, listOf(jump("2025-01-02", 3000.0, 3150.0)), TimeFrame.DAY))
        assertEquals(listOf(1 to 5), salaryJumpMarkers(days, listOf(jump("2025-04-02", 3000.0, 3150.0)), TimeFrame.DAY))
        assertEquals(
            emptyList<Pair<Int, Int>>(),
            salaryJumpMarkers(listOf(ChartPoint("2025-04-02 10:00", 1.0)), listOf(jump("2025-04-02", 3000.0, 3150.0)), TimeFrame.HOURS_6),
        )
    }

    @Test
    fun oneMarkerPerBucket() {
        val quarters = listOf(ChartPoint("2025-Q1", 1.0), ChartPoint("2025-Q2", 1.0))
        assertEquals(
            listOf(1 to 5),
            salaryJumpMarkers(quarters, listOf(jump("2025-04-02", 3000.0, 3150.0), jump("2025-05-02", 3150.0, 3300.0)), TimeFrame.QUARTER),
        )
    }
}
