package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.sliceAt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PcHoverTest {
    private val tip = IntSize(100, 20)

    @Test
    fun theTextStandsBesideTheMouseAndInsideTheChart() {
        assertEquals(IntOffset(60, 70), tipPlace(Offset(50f, 100f), tip, width = 400, gap = 10))
        // At the right end it goes left, at the top below; never under the pointer.
        assertEquals(IntOffset(270, 70), tipPlace(Offset(380f, 100f), tip, width = 400, gap = 10))
        assertEquals(IntOffset(60, 15), tipPlace(Offset(50f, 5f), tip, width = 400, gap = 10))
        // Wider than both sides: it starts at the edge.
        assertEquals(0, tipPlace(Offset(60f, 100f), tip, width = 120, gap = 10).x)
    }

    @Test
    fun aRingsSliceIsFoundClockwiseFromTheTop() {
        val size = IntSize(200, 200)
        val quarters = listOf(1.0, 1.0, 1.0, 1.0)
        fun at(x: Float, y: Float) = sliceAt(Offset(x, y), size, quarters)
        assertEquals(listOf<Int?>(0, 1, 2, 3), listOf(at(157f, 43f), at(157f, 157f), at(43f, 157f), at(43f, 43f)))
        assertNull(at(100f, 100f))
        assertNull(at(1f, 1f))
        assertNull(sliceAt(Offset(157f, 43f), size, emptyList()))
    }
}
