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
import java.io.IOException
import java.net.URI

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
    val dialog = FileDialog(dialogOwner, "", FileDialog.LOAD).apply { isMultipleMode = true; isVisible = true }
    onPicked(dialog.files.map(::pickedFileOf))
}

@Composable
actual fun rememberFileSaver(mimeType: String, onTarget: (SaveTarget?) -> Unit): (suggestedName: String) -> Unit = { name ->
    val dialog = FileDialog(dialogOwner, "", FileDialog.SAVE).apply { file = name; isVisible = true }
    onTarget(dialog.files.firstOrNull()?.let(::FileTarget))
}

private class FileTarget(private val file: File) : SaveTarget {
    override fun write(bytes: ByteArray) = file.writeBytes(bytes)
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
