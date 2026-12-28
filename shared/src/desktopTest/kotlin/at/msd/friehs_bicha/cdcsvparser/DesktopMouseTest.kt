package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcDeleteOnHover
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.Thumb
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcRightClick
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PcSettings
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** What only a mouse does, on a 200 x 200 picture of the real composables. */
@OptIn(ExperimentalComposeUiApi::class)
class DesktopMouseTest {
    @BeforeTest
    fun setUp() { pcSettings = PcSettings("/tmp") }

    @AfterTest
    fun tearDown() { pcSettings = null }

    private fun scene(content: @Composable () -> Unit, act: suspend ImageComposeScene.() -> Unit) = runBlocking(Dispatchers.Main) {
        val scene = ImageComposeScene(200, 200) { CdcsvTheme { content() } }
        try {
            scene.settle()
            scene.act()
            scene.settle()
        } finally {
            scene.close()
        }
    }

    private var frame = 0L
    private suspend fun ImageComposeScene.settle() = repeat(4) {
        render(frame++ * 50_000_000L)
        delay(10)
    }

    private fun ImageComposeScene.mouse(type: PointerEventType, x: Float, y: Float, pressed: Boolean = false, button: PointerButton? = null) =
        sendPointerEvent(type, Offset(x, y), buttons = PointerButtons(isPrimaryPressed = pressed && button != PointerButton.Secondary, isSecondaryPressed = pressed && button == PointerButton.Secondary), button = button)

    @Test
    fun theThumbTellsPlaceAndShare() {
        assertNull(Thumb.of(viewport = 200f, content = 200f, scrolled = 0f, minLength = 32f))
        val half = Thumb.of(viewport = 200f, content = 400f, scrolled = 200f, minLength = 32f)!!
        assertEquals(listOf(100f, 100f, 2f), listOf(half.top, half.length, half.contentPerPixel))
        // A long list keeps a thumb one can hit.
        assertEquals(32f, Thumb.of(200f, 100_000f, 0f, 32f)!!.length)
    }

    @Test
    fun theBarIsDraggedToTheEnd() {
        val state = ScrollState(0)
        scene({ Column(Modifier.fillMaxSize().pcVerticalScroll(state)) { Box(Modifier.fillMaxWidth().height(800.dp)) } }) {
            mouse(PointerEventType.Move, 196f, 10f)
            mouse(PointerEventType.Press, 196f, 10f, pressed = true, button = PointerButton.Primary)
            mouse(PointerEventType.Move, 196f, 85f, pressed = true)
            settle()
            assertTrue(state.value in 250..350, "half way: ${state.value}")
            mouse(PointerEventType.Move, 196f, 199f, pressed = true)
            mouse(PointerEventType.Release, 196f, 199f, button = PointerButton.Primary)
        }
        assertEquals(600, state.value)
    }

    @Test
    fun theRightButtonIsALongPress() {
        var long = 0
        scene({ Box(Modifier.fillMaxSize().pcRightClick { long++ }) }) {
            mouse(PointerEventType.Press, 50f, 50f, pressed = true, button = PointerButton.Primary)
            mouse(PointerEventType.Release, 50f, 50f, button = PointerButton.Primary)
            assertEquals(0, long)
            mouse(PointerEventType.Press, 50f, 50f, pressed = true, button = PointerButton.Secondary)
            mouse(PointerEventType.Release, 50f, 50f, button = PointerButton.Secondary)
        }
        assertEquals(1, long)
    }

    @Test
    fun aRowIsDeletedByItsBin() {
        var deleted = 0
        scene({ PcDeleteOnHover(onDelete = { deleted++ }) { Box(Modifier.fillMaxWidth().height(48.dp)) } }) {
            mouse(PointerEventType.Move, 176f, 24f)
            mouse(PointerEventType.Press, 176f, 24f, pressed = true, button = PointerButton.Primary)
            mouse(PointerEventType.Release, 176f, 24f, button = PointerButton.Primary)
        }
        assertEquals(1, deleted)
    }
}
