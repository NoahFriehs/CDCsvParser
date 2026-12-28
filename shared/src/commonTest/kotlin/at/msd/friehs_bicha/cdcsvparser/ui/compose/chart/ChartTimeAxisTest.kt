package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ChartTimeAxisTest {

    private val start = LocalDate(2026, 12, 20)
    private fun day(n: Int) = start.plus(n, DateTimeUnit.DAY)

    /** Windows of [minutes] over [days] days, beginning at 12:00. */
    private fun windows(days: Int, minutes: Int): List<String> {
        val perDay = 24 * 60 / minutes
        val first = 12 * 60 / minutes
        return (first until first + days * perDay).map { i ->
            val m = (i % perDay) * minutes
            "${day(i / perDay)} ${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}"
        }
    }

    private fun labels(keys: List<String>, frame: TimeFrame) = timeTicks(keys, frame).let { t -> t.indices.map { it to t.label(keys[it]) } }

    @Test
    fun aWeekNamesEachOfItsDaysAtMidnight() {
        val keys = windows(7, 15)
        val labels = labels(keys, TimeFrame.MINUTES_15)
        assertEquals((1..7).map { DateFormats.dayMonth(day(it)) }, labels.map { it.second })
        assertTrue(labels.all { keys[it.first].endsWith(" 00:00") })
    }

    @Test
    fun aMonthNamesEveryFourthDay() {
        val labels = labels(windows(30, 360), TimeFrame.HOURS_6).map { it.second }
        assertEquals(listOf(3, 7, 11, 15, 19, 23, 27).map { DateFormats.dayMonth(day(it)) }, labels)
    }

    /** A centered label at the very edge would be cut off or pushed onto its neighbour. */
    @Test
    fun noLabelSitsAtTheEdge() {
        // The last day began a quarter of an hour ago.
        val keys = windows(7, 15).let { all -> all.take(all.indexOfLast { it.endsWith(" 00:00") } + 2) }
        val at = labels(keys, TimeFrame.MINUTES_15).map { it.first }
        assertEquals(6, at.size)
        assertTrue(at.all { it > keys.size * 0.03 && it < keys.size * 0.97 })
        assertTrue(at.zipWithNext { a, b -> b - a }.all { it == 96 })
    }

    @Test
    fun oneDayNamesItsHours() {
        val labels = labels(windows(1, 15).take(24), TimeFrame.MINUTES_15).map { it.second }
        assertEquals(listOf("12:45", "14:15", "15:45", "17:15"), labels)
    }

    @Test
    fun dailyRangesHaveFiveToSixShortLabels() {
        val quarter = labels((0 until 90).map { day(it).toString() }, TimeFrame.DAY).map { it.second }
        assertEquals(6, quarter.size)
        assertTrue(quarter.all { it.length <= 6 }, quarter.toString())
        val years = labels((0 until 900).map { day(it).toString() }, TimeFrame.DAY).map { it.second }
        assertEquals(5, years.size)
        assertEquals(5, years.distinct().size)
        assertTrue(labels(emptyList(), TimeFrame.DAY).isEmpty())
        assertEquals(3, labels((0 until 3).map { day(it).toString() }, TimeFrame.DAY).size)
    }

    @Test
    fun aDayWithoutItsYear() {
        assertEquals("21.12.", DateFormats.dayMonth(day(1), "de"))
        assertEquals("12/21", DateFormats.dayMonth(day(1), "en-US"))
    }

    /** The comparison follows the benchmark's own intraday prices, before them the last close. */
    @Test
    fun theBenchmarkIsDrawnBelowADay() {
        val keys = listOf("2026-12-21 00:00", "2026-12-21 06:00", "2026-12-21 12:00", "2026-12-21 18:00")
        val values = keys.map { ChartPoint(it, 100.0) }
        val daily = listOf(LocalDate(2026, 12, 20).toEpochDays() to 10.0, LocalDate(2026, 12, 21).toEpochDays() to 99.0)
        val noon = toEpochSecond(keys[2])
        val line = ChartBenchmark.line(values, daily, TimeFrame.HOURS_6, fine = listOf(noon - 60 to 12.0, noon + 3600 to 15.0))
        // Like the portfolio, at each window's end.
        assertEquals(listOf<Double?>(100.0, 120.0, 150.0, 150.0), line)
        // A ticker without intraday prices keeps the last close, never one from later that day.
        assertEquals(List<Double?>(4) { 100.0 }, ChartBenchmark.line(values, daily, TimeFrame.HOURS_6))
    }
}
