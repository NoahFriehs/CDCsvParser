package at.msd.friehs_bicha.cdcsvparser.desktop

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragData
import androidx.compose.ui.draganddrop.dragData
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import at.msd.friehs_bicha.cdcsvparser.DesktopApp
import at.msd.friehs_bicha.cdcsvparser.core.JniCoreNative
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_brand
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppNavHost
import at.msd.friehs_bicha.cdcsvparser.ui.nav.SharedFiles
import at.msd.friehs_bicha.cdcsvparser.ui.platform.buildName
import at.msd.friehs_bicha.cdcsvparser.ui.platform.dialogOwner
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pickedFileOf
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.GraphicsEnvironment
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import java.util.Properties
import javax.imageio.ImageIO
import kotlin.system.exitProcess
import org.jetbrains.compose.resources.painterResource

/** The name the packaging left beside the core. */
internal fun buildNameIn(folder: File): String? = runCatching {
    File(folder, "build.properties").inputStream().use { Properties().apply { load(it) } }.getProperty("name")
}.getOrNull()

/** `--data <folder>` = another folder than the user's (tests, a second set of data). */
fun main(args: Array<String>) {
    val folder = args.indexOf("--data").takeIf { it >= 0 }?.let { args.getOrNull(it + 1) }?.let(::File)?.absoluteFile?.let(DesktopApp::dataFolder) ?: DesktopApp.defaultFolder()
    val instance = OneInstance.ofOrShown(folder) ?: exitProcess(0)
    // Set in the packaged app only: a run from the build names the library itself.
    System.getProperty("compose.application.resources.dir")?.let {
        System.setProperty(JniCoreNative.LIBRARY_PATH, File(it, System.mapLibraryName("cdcsvparser")).path)
    }
    buildName = System.getProperty("compose.application.resources.dir")?.let { buildNameIn(File(it)) } ?: "dev"
    DesktopApp.start(folder, debug = false)
    val place = WindowPlace(File(folder, "window.properties"), DesktopScale.factor / javaScale())
    application {
        val state = rememberWindowState(size = place.size, position = place.position, placement = place.placement)
        Window(
            onCloseRequest = {
                place.store(state)
                // Closed at once for the user; the process ends when everything is stored.
                dialogOwner?.isVisible = false
                instance.stopListening()
                try {
                    DesktopApp.finish()
                } finally {
                    // Kept, the lock would turn every later start away from a window nobody sees.
                    instance.release()
                    exitApplication()
                }
            },
            state = state,
            title = "CDCsvParser",
            icon = painterResource(Res.drawable.ic_brand),
        ) {
            DisposableEffect(window) {
                window.minimumSize = Dimension((MIN_WIDTH * place.scale).toInt(), (MIN_HEIGHT * place.scale).toInt())
                dialogOwner = window
                DesktopApp.trayPicture = trayPicture()
                val comeForward = {
                    EventQueue.invokeLater {
                        state.isMinimized = false
                        window.toFront()
                        window.requestFocus()
                    }
                }
                instance.listen(comeForward)
                DesktopApp.notifier.onClick = comeForward
                onDispose { dialogOwner = null }
            }
            val java = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(maxOf(java.density, DesktopScale.factor), java.fontScale)) {
                CdcsvTheme { Box(Modifier.fillMaxSize().filesDropped()) { AppNavHost(showLoginFirst = false) } }
            }
        }
    }
    exitProcess(0)
}

/** The program's own icon beside the clock; Windows scales it. */
private fun trayPicture(): BufferedImage? = runCatching {
    Thread.currentThread().contextClassLoader.getResourceAsStream("tray.png")?.use(ImageIO::read)
}.getOrNull()

/** What Java scales windows by on its own. */
private fun javaScale(): Float = runCatching {
    GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration.defaultTransform.scaleX.toFloat()
}.getOrDefault(1f)

private const val MIN_WIDTH = 360
private const val MIN_HEIGHT = 480

/** Files dropped on the window go the way of files another Android app shares: into the import. */
@OptIn(ExperimentalComposeUiApi::class)
@androidx.compose.runtime.Composable
private fun Modifier.filesDropped(): Modifier {
    val target = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val dropped = event.dragData() as? DragData.FilesList ?: return false
                val files = dropped.readFiles().mapNotNull { runCatching { File(URI(it)) }.getOrNull() }.filter { it.isFile }
                SharedFiles.offer(files.map(::pickedFileOf))
                return files.isNotEmpty()
            }
        }
    }
    return dragAndDropTarget(shouldStartDragAndDrop = { it.dragData() is DragData.FilesList }, target = target)
}
