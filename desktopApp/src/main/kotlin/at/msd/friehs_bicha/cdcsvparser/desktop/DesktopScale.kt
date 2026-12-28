package at.msd.friehs_bicha.cdcsvparser.desktop

import java.util.concurrent.TimeUnit

/**
 * The desktop's scale as X11 programs are told it: `Xft.dpi`, 96 = 100 %.
 * Java itself reads only whole numbers (GDK_SCALE), so 160 % stays 100 % there.
 */
object DesktopScale {
    /** 1.0 where nothing is said (Windows and macOS hand Java the right one). */
    val factor: Float by lazy { parse(resources()) ?: 1f }

    internal fun parse(resources: String): Float? =
        resources.lineSequence().firstOrNull { it.startsWith("Xft.dpi:") }
            ?.substringAfter(':')?.trim()?.toFloatOrNull()
            ?.takeIf { it.isFinite() && it > 0f }
            ?.let { (it / 96f).coerceIn(1f, 4f) }

    private fun resources(): String {
        if (!System.getProperty("os.name").startsWith("Linux")) return ""
        return runCatching {
            val asked = ProcessBuilder("xrdb", "-query").redirectError(ProcessBuilder.Redirect.DISCARD).start()
            // A display that does not answer must not hold the start.
            val end = Thread { if (!asked.waitFor(2, TimeUnit.SECONDS)) asked.destroyForcibly() }.apply { isDaemon = true; start() }
            asked.inputStream.bufferedReader().use { it.readText() }.also { end.join() }
        }.getOrDefault("")
    }
}
