package at.msd.friehs_bicha.cdcsvparser

import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS")
private val STAMPED = Regex("""^\d{4}-\d\d-\d\d \d\d:\d\d:\d\d\.\d{3} """)

/** Now, as both app logs stamp their lines. */
internal fun logNow(): String = LocalDateTime.now().format(STAMP)

/**
 * The lines of [logFile] written since [since] ([logNow]). By their time, not
 * by their place in the file: the core cuts a long log to its newest lines at
 * ANY of its starts, also at a second one within a test.
 */
internal fun logLinesSince(logFile: File, since: String): List<String> {
    if (!logFile.exists()) return emptyList()
    return logFile.readLines()
        .dropWhile { !STAMPED.containsMatchIn(it) || it.take(since.length) < since }
        .filter { it.isNotBlank() }
}
