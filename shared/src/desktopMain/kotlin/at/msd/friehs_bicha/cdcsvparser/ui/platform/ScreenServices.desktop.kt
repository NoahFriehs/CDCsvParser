package at.msd.friehs_bicha.cdcsvparser.ui.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Far above any export or statement. */
private const val MAX_PICK_BYTES = 100L * 1024 * 1024

/** [file], read when the import asks for it. */
fun pickedFileOf(file: File) = PickedFile {
    if (file.length() > MAX_PICK_BYTES) throw IOException("a file of ${file.length()} bytes")
    file.readBytes()
}

/** The window the system's dialogs belong to; set while it is open. */
var dialogOwner: Frame? = null

@Composable
actual fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit = {
    val files = WindowsFileDialog.show(dialogOwner, suggestedName = null)
        ?: FileDialog(dialogOwner, "", FileDialog.LOAD).apply { isMultipleMode = true; isVisible = true }.files.asList()
    onPicked(files.map(::pickedFileOf))
}

@Composable
actual fun rememberFileSaver(mimeType: String, onTarget: (SaveTarget?) -> Unit): (suggestedName: String) -> Unit = { name ->
    val files = WindowsFileDialog.show(dialogOwner, name)
        ?: FileDialog(dialogOwner, "", FileDialog.SAVE).apply { file = name; isVisible = true }.files.asList()
    onTarget(files.firstOrNull()?.let(::FileTarget))
}

/** The old file stays until the new one is whole: it may be the only backup. */
internal class FileTarget(chosen: File) : SaveTarget {
    // Through a link: the file it leads to is replaced, not the link.
    private val file = chosen.canonicalFile

    override fun write(bytes: ByteArray) {
        if (!file.exists()) return file.writeBytes(bytes)
        val new = File(file.parentFile, ".${file.name}.${System.nanoTime()}.part")
        val out = try {
            FileOutputStream(new)
        } catch (_: IOException) {
            // No new file may be made there, only this one written.
            return file.writeBytes(bytes)
        }
        try {
            out.use {
                it.write(bytes)
                it.fd.sync()
            }
            try {
                Files.move(new.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: IOException) {
                // Held by another program, or a place that replaces nothing. There was room for the whole of it.
                file.writeBytes(bytes)
            }
        } finally {
            new.delete()
        }
    }

    override fun read(): ByteArray = file.readBytes()
}

/** The desktop asks for no permission; its system settings are not ours to open. */
@Composable
actual fun rememberNotificationAccess(onAnswer: () -> Unit): NotificationAccess = remember {
    object : NotificationAccess {
        override fun enabled() = true
        override fun ask() = false
        override fun openSettings() = Unit
    }
}

@Composable
actual fun rememberClipboard(): (label: String, text: String) -> Boolean = { _, text ->
    runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
        .onFailure { FileLog.w("Clipboard", "Copying failed: $it") }.isSuccess
}

@Composable
actual fun rememberMailSender(): (address: String) -> Unit = { address ->
    runCatching { Desktop.getDesktop().mail(URI("mailto", address, null)) }.onFailure { FileLog.w("Mail", "No mail program: $it") }
}

@Composable
actual fun rememberReduceMotion(): Boolean = false

/** No desktop system hides a window from screenshots. */
@Composable
actual fun SecureWhileShown() = Unit
