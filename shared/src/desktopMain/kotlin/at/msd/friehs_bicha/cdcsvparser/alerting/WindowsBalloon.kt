package at.msd.friehs_bicha.cdcsvparser.alerting

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import java.awt.EventQueue
import java.awt.SystemTray
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/**
 * Notifications on Windows through Java's tray icon: Windows shows its
 * balloon as one of its own notifications. The icon comes with the first
 * one and stays until the app closes: without it Windows takes them back.
 */
internal class WindowsBalloon(private val icon: () -> BufferedImage) {
    private var tray: TrayIcon? = null

    /** What a click on the notification does; Windows shows one at a time, so it is the last one's. */
    private var onClick: () -> Unit = {}

    /** false = Windows took none. Any thread but the one that draws. */
    fun show(message: AlertMessage, clicked: () -> Unit): Boolean {
        var shown = false
        runCatching {
            EventQueue.invokeAndWait {
                val target = tray ?: TrayIcon(icon(), "CDCsvParser").also {
                    it.isImageAutoSize = true
                    it.addActionListener { onClick() }
                    SystemTray.getSystemTray().add(it)
                    tray = it
                }
                onClick = clicked
                target.displayMessage(cut(message.title, TITLE), cut(message.body, BODY), TrayIcon.MessageType.NONE)
                shown = true
            }
        }.onFailure { FileLog.w("AlertNotifier", "No notification: $it") }
        return shown
    }

    companion object {
        // What Windows keeps of the two texts; longer ones end in the middle of a word without a sign.
        internal const val TITLE = 63
        internal const val BODY = 255

        internal fun cut(text: String, limit: Int): String = if (text.length <= limit) text else text.take(limit - 1).trimEnd() + "\u2026"

        fun available(os: String = System.getProperty("os.name"), tray: () -> Boolean = SystemTray::isSupported): Boolean =
            os.startsWith("Windows") && runCatching(tray).getOrDefault(false)
    }
}
