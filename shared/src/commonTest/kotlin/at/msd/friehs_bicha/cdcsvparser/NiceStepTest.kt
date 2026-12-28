package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.YRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.niceStep
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NiceStepTest {

    @Test
    fun roundsUpToOneTwoTwoFiveOrFive() {
        assertEquals(2_000.0, niceStep(11_000.0, 6), 1e-9)
        assertEquals(2_500.0, niceStep(11_000.0, 5), 1e-9)
        assertEquals(5_000.0, niceStep(14_000.0, 4), 1e-9)
        assertEquals(10.0, niceStep(95.0, 10), 1e-9)
        assertEquals(0.5, niceStep(1.8, 4), 1e-9)
    }

    @Test
    fun anExactStepIsKept() {
        assertEquals(20.0, niceStep(100.0, 5), 1e-9)
        assertEquals(1_000.0, niceStep(4_000.0, 4), 1e-9)
    }

    @Test
    fun noLinesTooMany() {
        listOf(1.0, 7.3, 123.0, 9_999.0, 1.0e6, 3.3e7).forEach { span ->
            (2..8).forEach { lines ->
                val step = niceStep(span, lines)
                assertTrue(span / step <= lines + 1e-9, "$span / $step > $lines")
            }
        }
    }

    @Test
    fun noValueLiesBeyondTheLastLabel() {
        listOf(0.0 to 4_264.77, 61.25 to 35_691.4, -864.88 to 142.7, -2_500.0 to 0.0, 99.0 to 101.0, 5.0 to 5.0).forEach { (low, high) ->
            (4..6).forEach { lines ->
                val r = YRange.of(listOf(low, high), lines)
                assertTrue(r.min <= low && r.max >= high, "$low..$high outside $r")
                // Both ends are grid lines, so both carry a label.
                listOf(r.min, r.max).forEach { end -> assertEquals(0.0, (end / r.step) - (end / r.step).roundToLong(), 1e-6) }
                assertTrue((r.max - r.min) / r.step <= lines + 1e-6, "too many lines: $r")
            }
        }
        // An exact step gets no empty one on top.
        assertEquals(YRange(0.0, 5_000.0, 1_000.0), YRange.of(0.0, 5_000.0, lines = 5))
    }

    @Test
    fun aFewCentsBelowZeroAddNoStep() {
        assertEquals(YRange.of(0.0, 61_000.0, lines = 5), YRange.of(-0.03, 61_000.0, lines = 5))
        // A bottom that can be seen keeps its room.
        assertTrue(YRange.of(-864.88, 61_000.0, lines = 5).min <= -864.88)
        assertTrue(YRange.of(-0.03, 1.0, lines = 5).min <= -0.03)
    }

    @Test
    fun anEmptyOrBrokenSpanFallsBackToOne() {
        assertEquals(1.0, niceStep(0.0, 5), 0.0)
        assertEquals(1.0, niceStep(-3.0, 5), 0.0)
        assertEquals(1.0, niceStep(Double.NaN, 5), 0.0)
        assertEquals(1.0, niceStep(Double.POSITIVE_INFINITY, 5), 0.0)
        assertEquals(1.0, niceStep(10.0, 0), 0.0)
    }
}
