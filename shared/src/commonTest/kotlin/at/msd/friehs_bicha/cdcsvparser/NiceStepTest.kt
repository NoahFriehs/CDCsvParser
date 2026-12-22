package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.compose.niceStep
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
    fun anEmptyOrBrokenSpanFallsBackToOne() {
        assertEquals(1.0, niceStep(0.0, 5), 0.0)
        assertEquals(1.0, niceStep(-3.0, 5), 0.0)
        assertEquals(1.0, niceStep(Double.NaN, 5), 0.0)
        assertEquals(1.0, niceStep(Double.POSITIVE_INFINITY, 5), 0.0)
        assertEquals(1.0, niceStep(10.0, 0), 0.0)
    }
}
