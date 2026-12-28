package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.WrapUpLines
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyLink
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyNode
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SankeyChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.MoversBeside
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** What a tablet or a PC window shows differently, on pictures of the real composables. */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopWideLayoutTest {
    private var frame = 0L

    private suspend fun ImageComposeScene.settle() = repeat(6) {
        render(frame++ * 50_000_000L)
        delay(10)
    }

    private fun scene(width: Int, height: Int, content: @Composable () -> Unit, act: suspend ImageComposeScene.() -> Unit) = runBlocking(Dispatchers.Main) {
        val scene = ImageComposeScene(width, height) { content() }
        try {
            scene.settle()
            scene.act()
        } finally {
            scene.close()
        }
    }

    /** A tablet that is turned: the names get less room, the page and its running gesture stay. */
    @Test
    fun aTapAfterATurnNamesThePartUnderIt() {
        var window by mutableStateOf(IntSize(1280, 800))
        val info = object : WindowInfo {
            override val isWindowFocused = true
            override val containerSize get() = window
        }
        val model = SankeyModel(
            listOf(
                SankeyNode("in", "in", 10.0, 0, SankeyKind.INCOME), SankeyNode("hub", "hub", 10.0, 1, SankeyKind.TOTAL),
                SankeyNode("net", "net", 10.0, 2, SankeyKind.NET),
            ),
            listOf(SankeyLink("in", "hub", 10.0), SankeyLink("hub", "net", 10.0)), 10.0,
        )
        val picked = mutableListOf<List<String>>()
        scene(700, 600, {
            CompositionLocalProvider(LocalWindowInfo provides info) {
                CdcsvTheme { SankeyChart(model, 3, "", "", Modifier.fillMaxWidth(), onPicked = { picked += it }) { label, _, _ -> label } }
            }
        }) {
            suspend fun tap(x: Float) {
                sendPointerEvent(PointerEventType.Press, Offset(x, 100f))
                settle()
                sendPointerEvent(PointerEventType.Release, Offset(x, 100f))
                settle()
            }
            // The last column begins at 700 - 176 - 10, turned at 700 - 96 - 10. The first tap leaves its gesture waiting for the next.
            tap(519f)
            window = IntSize(800, 1280)
            settle()
            tap(599f)
        }
        assertEquals(listOf(listOf("net"), listOf("net")), picked)
    }

    @Test
    fun aLongListOfMoversLeavesItsFilterVisible() {
        val movers = (1..60).map { WrapUpLines.Mover("C$it", 0.5) }
        var filter = IntSize.Zero
        scene(960, 680, {
            CdcsvTheme {
                Column(Modifier.fillMaxSize()) {
                    MoversBeside(WrapUpLines.Sides(movers, movers), emptyMap()) {
                        Box(Modifier.fillMaxWidth().height(48.dp).onSizeChanged { filter = it })
                    }
                }
            }
        }) {}
        assertEquals(48, filter.height)
    }
}
