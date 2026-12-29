package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.PanelChip
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.selectionPopModifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/** The chart panel's chips keep the touch target of 48 dp (a scene of density 1: 1 dp = 1 px). */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopPanelChipTest {

    private fun sizesOf(content: @Composable (Modifier, Modifier) -> Unit): List<IntSize> = runBlocking(Dispatchers.Main) {
        val sizes = arrayOf(IntSize.Zero, IntSize.Zero)
        val scene = ImageComposeScene(600, 400) {
            CdcsvTheme { Column { content(Modifier.onSizeChanged { sizes[0] = it }, Modifier.onSizeChanged { sizes[1] = it }) } }
        }
        try {
            repeat(3) { scene.render(it * 50_000_000L) }
        } finally {
            scene.close()
        }
        sizes.toList()
    }

    @Test
    fun theSelectionPopKeepsTheModifiersBeforeIt() {
        val sizes = sizesOf { first, second ->
            Box(first) { Box(Modifier.a11yTarget()) }
            Box(second) { Box(Modifier.a11yTarget().selectionPopModifier(true)) }
        }
        assertEquals(List(2) { IntSize(48, 48) }, sizes)
    }

    @Test
    fun aChipIsATouchTargetWhetherSelectedOrNot() {
        val sizes = sizesOf { first, second ->
            Box(first) { PanelChip(selected = false, onClick = {}, label = "1W") }
            Box(second) { PanelChip(selected = true, onClick = {}, label = "1W") }
        }
        assertTrue(sizes.all { it.width >= 48 && it.height == 48 }, "$sizes")
    }
}
