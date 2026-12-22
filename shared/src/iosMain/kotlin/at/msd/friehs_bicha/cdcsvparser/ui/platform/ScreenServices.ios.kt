package at.msd.friehs_bicha.cdcsvparser.ui.platform

import androidx.compose.runtime.Composable

// The iOS app brings these. Services a screen asks for while it draws answer
// "off"; the ones behind a tap fail loudly.

private fun missing(what: String): Nothing = throw NotImplementedError("No iOS $what yet")

@Composable
actual fun rememberFilePicker(onPicked: (List<PickedFile>) -> Unit): () -> Unit = { missing("file picker") }

@Composable
actual fun rememberFileSaver(mimeType: String, onTarget: (SaveTarget?) -> Unit): (suggestedName: String) -> Unit =
    { missing("file saver") }

@Composable
actual fun rememberNotificationAccess(onAnswer: () -> Unit): NotificationAccess = NoNotifications

private object NoNotifications : NotificationAccess {
    override fun enabled(): Boolean = false

    override fun ask(): Boolean = false

    override fun openSettings() = missing("notification settings")
}

@Composable
actual fun rememberClipboard(): (label: String, text: String) -> Boolean = { _, _ -> false }

@Composable
actual fun rememberMailSender(): (address: String) -> Unit = { missing("mail") }

@Composable
actual fun rememberReduceMotion(): Boolean = false

@Composable
actual fun SecureWhileShown() = Unit
