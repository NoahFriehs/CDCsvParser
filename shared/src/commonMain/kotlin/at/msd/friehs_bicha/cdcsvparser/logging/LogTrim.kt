package at.msd.friehs_bicha.cdcsvparser.logging

import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.readLines
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import kotlinx.io.files.Path

/**
 * Size cap for the app log file. Pure file logic (JVM testable): the
 * caller decides when it runs and which writer has to reopen afterwards.
 */
internal object LogTrim {

    const val MAX_BYTES = 100_000L

    /**
     * Shrinks [file] to its newest whole lines totalling at most half of
     * [maxBytes] once it grew past [maxBytes]. The gate is the size alone:
     * a few very long lines (stack traces, dumps) must not pin a big file.
     *
     * The tail is written to a sibling temp file and renamed over the
     * original, so a crash mid-trim leaves either the old or the new log,
     * never a truncated one.
     *
     * @return true when the file was rewritten
     */
    fun trimIfNeeded(file: Path, maxBytes: Long = MAX_BYTES): Boolean {
        if (!file.exists() || file.length() <= maxBytes) return false
        val budget = maxBytes / 2
        val kept = ArrayDeque<String>()
        var size = 0L
        for (line in file.readLines().asReversed()) {
            val lineBytes = line.encodeToByteArray().size + 1L
            if (size + lineBytes > budget) break
            kept.addFirst(line)
            size += lineBytes
        }
        // Trailing newline: the appending writer continues on a fresh line.
        return runCatching {
            file.writeAtomic(kept.joinToString(separator = "\n", postfix = if (kept.isEmpty()) "" else "\n"))
        }.isSuccess
    }
}
