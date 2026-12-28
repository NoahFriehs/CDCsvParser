package at.msd.friehs_bicha.cdcsvparser.alerting

import at.msd.friehs_bicha.cdcsvparser.app.FiredLine
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RequestedScreen
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScreenRequest
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The core's alerts as notifications of the desktop: on Linux through its
 * `notify-send` (the JVM's own way, a tray icon, shows nothing under Wayland),
 * on Windows through [balloon]. Neither = the alerts page is not offered.
 */
class DesktopNotifier(
    private val program: File? = find(),
    /** Shows one and calls back on a click; false = refused. */
    private val balloon: ((AlertMessage, () -> Unit) -> Boolean)? = null,
    private val start: (List<String>) -> Process = { ProcessBuilder(it).redirectError(ProcessBuilder.Redirect.DISCARD).start() },
) {
    val available: Boolean get() = program != null || balloon != null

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
        balloon?.let { show -> return show(message) { clicked(message.screen) } }
        val path = program?.path ?: return false
        // An older program knows neither the id nor the click: better a plain notification than none.
        return run(commandFor(message, path, shown[keyOf(message)]), message) || run(plainCommandFor(message, path), message)
    }

    /** false = the program ended with an error: the core does not report a crossing twice, so it must not count as sent. */
    private fun run(command: List<String>, message: AlertMessage): Boolean {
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
        // One that waits for the click is still running: it was shown.
        val failed = process.waitFor(ANSWER_MS, TimeUnit.MILLISECONDS) && process.exitValue() != 0
        if (failed) FileLog.w(TAG, "The notification program ended with ${process.exitValue()}.")
        return !failed
    }

    private fun clicked(screen: RequestedScreen?) {
        screen?.let(ScreenRequest::open)
        onClick()
    }

    companion object {
        private const val TAG = "AlertNotifier"
        private const val CLICKED = "default"
        private const val ANSWER_MS = 1_000L

        private fun keyOf(message: AlertMessage) = message.kind + message.alertId

        internal fun find(path: String = System.getenv("PATH").orEmpty()): File? =
            path.split(File.pathSeparatorChar).filter { it.isNotEmpty() }.map { File(it, "notify-send") }.firstOrNull { it.canExecute() }

        internal fun commandFor(message: AlertMessage, program: String, replaces: String?): List<String> =
            listOf(program, "--app-name=CDCsvParser", "--print-id", "--action=$CLICKED=CDCsvParser") +
                listOfNotNull(replaces?.let { "--replace-id=$it" }) + textsOf(message)

        internal fun plainCommandFor(message: AlertMessage, program: String): List<String> =
            listOf(program, "--app-name=CDCsvParser") + textsOf(message)

        // After "--" a name that begins with a dash is no option; the text is read as markup.
        private fun textsOf(message: AlertMessage): List<String> =
            listOf("--", message.title, message.body.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
    }
}
