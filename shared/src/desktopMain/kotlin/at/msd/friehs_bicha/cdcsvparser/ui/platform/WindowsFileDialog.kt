package at.msd.friehs_bicha.cdcsvparser.ui.platform

import androidx.compose.ui.awt.ComposeWindow
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import java.awt.EventQueue
import java.awt.Frame
import java.awt.Toolkit
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

/**
 * The file dialogs of today's Windows. AWT's `FileDialog` opens the one from
 * before Vista there. The native half lies in the library of the core, which
 * is loaded long before a dialog opens.
 */
internal object WindowsFileDialog {
    private val isWindows = System.getProperty("os.name").startsWith("Windows")

    /** The chosen files, none = cancelled; null = there is no such dialog here. [suggestedName] null = open, else save. UI thread. */
    fun show(owner: Frame?, suggestedName: String?): List<File>? {
        if (!isWindows) return null
        val window = (owner as? ComposeWindow)?.windowHandle ?: 0L
        val chosen = AtomicReference<Array<String>?>()
        // The dialog blocks its thread; the window behind it has to go on drawing.
        val loop = Toolkit.getDefaultToolkit().systemEventQueue.createSecondaryLoop()
        // Started from inside the loop: an end before its beginning would leave it running.
        EventQueue.invokeLater {
            thread(name = "file-dialog") {
                try {
                    chosen.set(nativeShow(window, suggestedName))
                } catch (e: UnsatisfiedLinkError) {
                    FileLog.e("WindowsFileDialog", "The library has no file dialog: ${e.message}")
                } finally {
                    loop.exit()
                }
            }
        }
        loop.enter()
        return chosen.get()?.map(::File)
    }

    private external fun nativeShow(owner: Long, suggestedName: String?): Array<String>?
}
