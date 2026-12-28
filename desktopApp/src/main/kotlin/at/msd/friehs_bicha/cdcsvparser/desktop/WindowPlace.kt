package at.msd.friehs_bicha.cdcsvparser.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.io.File
import java.util.Properties

/** Where the window stood when the app was closed; a place no screen shows any more is forgotten. */
class WindowPlace(private val file: File, scale: Float = 1f) {
    /** The content is drawn larger than Java knows: a first window grows with it. */
    val scale = scale.coerceAtLeast(1f)

    private val stored = Properties().apply { runCatching { file.inputStream().use(::load) } }

    private fun number(key: String) = stored.getProperty(key)?.toFloatOrNull()?.takeIf { it.isFinite() }

    val size: DpSize = DpSize((number("width") ?: (1100f * this.scale)).coerceIn(360f, 8000f).dp, (number("height") ?: (800f * this.scale)).coerceIn(480f, 8000f).dp)

    val placement: WindowPlacement = if (stored.getProperty("maximized") == "true") WindowPlacement.Maximized else WindowPlacement.Floating

    val position: WindowPosition = run {
        val x = number("x") ?: return@run WindowPosition.PlatformDefault
        val y = number("y") ?: return@run WindowPosition.PlatformDefault
        if (onAScreen(x, y)) WindowPosition(x.dp, y.dp) else WindowPosition.PlatformDefault
    }

    private fun onAScreen(x: Float, y: Float): Boolean = runCatching {
        // The title bar's left end has to be reachable.
        val grip = Rectangle(x.toInt(), y.toInt(), 100, 30)
        GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { it.defaultConfiguration.bounds.intersects(grip) }
    }.getOrDefault(false)

    fun store(state: WindowState) {
        val maximized = state.placement == WindowPlacement.Maximized
        stored.setProperty("maximized", maximized.toString())
        // Maximized, the size is the screen's: the one from before stays.
        if (!maximized) {
            stored.setProperty("width", state.size.width.value.toString())
            stored.setProperty("height", state.size.height.value.toString())
            if (state.position.isSpecified) {
                stored.setProperty("x", state.position.x.value.toString())
                stored.setProperty("y", state.position.y.value.toString())
            }
        }
        runCatching { file.outputStream().use { stored.store(it, null) } }
    }
}
