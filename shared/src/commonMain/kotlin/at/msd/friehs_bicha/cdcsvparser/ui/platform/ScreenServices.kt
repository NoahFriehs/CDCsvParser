package at.msd.friehs_bicha.cdcsvparser.ui.platform

import androidx.compose.runtime.Composable

/** A file the user picked; the read blocks (off the main thread) and throws when the file is not readable. */
fun interface PickedFile {
    fun readBytes(): ByteArray
}

/** Where the user wants a file written; both calls block (off the main thread) and throw when they fail. */
interface SaveTarget {
    fun write(bytes: ByteArray)

    /** What lies there now. */
    fun read(): ByteArray
}

/** Opens the system's file picker (several files, any type); an empty list = cancelled. */
@Composable
expect fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit

/** Asks where to save a file of [mimeType] under a suggested name; null = cancelled. */
@Composable
expect fun rememberFileSaver(mimeType: String, onTarget: (SaveTarget?) -> Unit): (suggestedName: String) -> Unit

/** The user's say over the app's notifications. */
interface NotificationAccess {
    fun enabled(): Boolean

    /** Asks for the permission where it is missing; false = nothing to ask. */
    fun ask(): Boolean

    fun openSettings()
}

/** [onAnswer] runs once the user answered an [NotificationAccess.ask] that returned true. */
@Composable
expect fun rememberNotificationAccess(onAnswer: () -> Unit = {}): NotificationAccess

/** Puts a text on the clipboard; false = the system refused it. */
@Composable
expect fun rememberClipboard(): (label: String, text: String) -> Boolean

/** Opens a new mail to an address in the user's mail app. */
@Composable
expect fun rememberMailSender(): (address: String) -> Unit

/** The user switched the system's animations off. */
@Composable
expect fun rememberReduceMotion(): Boolean

/** Marks the calling screen as protected (see [at.msd.friehs_bicha.cdcsvparser.util.SecureScreens]). */
@Composable
expect fun SecureWhileShown()
