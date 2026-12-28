package at.msd.friehs_bicha.cdcsvparser.alerting

import at.msd.friehs_bicha.cdcsvparser.app.FiredLine
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScreenRequest
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * The core's alerts as notifications of the Linux desktop, through its
 * `notify-send`: the JVM's own way (a tray icon) shows nothing under Wayland.
 * null [program] = this system has none, and the alerts page is not offered.
 */
class DesktopNotifier(
    private val program: File? = find(),
    private val start: (List<String>) -> Process = { ProcessBuilder(it).redirectError(ProcessBuilder.Redirect.DISCARD).start() },
) {
    val available: Boolean get() = program != null

    /** Brings the window forward once a notification was clicked. */
    @Volatile
    var onClick: () -> Unit = {}

    /** Alert -> the id its last notification got: the next one of the same alert takes its place. */
    private val shown = ConcurrentHashMap<String, String>()

    /** Posts the core's FIRED [lines]; how many went out. Blocking (reads the texts): off the main thread. */
    fun send(lines: List<String>): Int = lines.count { line ->
        val fired = FiredLine.parse(line)
        if (fired == null) FileLog.e(TAG, "Unparseable FIRED line (contract drift?): ${line.substringBefore(';')}")
        fired?.let(::alertMessage)?.let(::post) ?: false
    }

    internal fun post(message: AlertMessage): Boolean {
        val command = commandFor(message, program?.path ?: return false, shown[keyOf(message)])
        val process = runCatching { start(command) }.onFailure { FileLog.w(TAG, "No notification: $it") }.getOrNull() ?: return false
        // It lives as long as the notification: the first line is the id, a second one the click.
        thread(isDaemon = true, name = "notification") {
            runCatching {
                process.inputStream.bufferedReader().useLines { out ->
                    out.forEachIndexed { i, text ->
                        if (i == 0) shown[keyOf(message)] = text.trim() else if (text.trim() == CLICKED) clicked(message.screen)
                    }
                }
            }
        }
        return true
    }

    private fun clicked(screen: RequestedScreen?) {
        screen?.let(ScreenRequest::open)
        onClick()
    }

    companion object {
        private const val TAG = "AlertNotifier"
        private const val CLICKED = "default"

        private fun keyOf(message: AlertMessage) = message.kind + message.alertId

        internal fun find(path: String = System.getenv("PATH").orEmpty()): File? =
            path.split(File.pathSeparatorChar).filter { it.isNotEmpty() }.map { File(it, "notify-send") }.firstOrNull { it.canExecute() }

        internal fun commandFor(message: AlertMessage, program: String, replaces: String?): List<String> =
            listOf(program, "--app-name=CDCsvParser", "--print-id", "--action=$CLICKED=CDCsvParser") +
                listOfNotNull(replaces?.let { "--replace-id=$it" }) +
                // After "--" a name that begins with a dash is no option; the text is read as markup.
                listOf("--", message.title, message.body.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
    }
}
