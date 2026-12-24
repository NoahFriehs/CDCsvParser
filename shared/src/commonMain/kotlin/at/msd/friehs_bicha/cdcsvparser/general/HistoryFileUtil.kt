package at.msd.friehs_bicha.cdcsvparser.general

import at.msd.friehs_bicha.cdcsvparser.core.SYNC_FILE_PREFIX
import kotlinx.io.files.Path
import kotlinx.datetime.LocalDate
import at.msd.friehs_bicha.cdcsvparser.util.readBytes
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.lastModified
import org.kotlincrypto.hash.sha2.SHA256

/**
 * Pure kernels for the upload history list : content-identity
 * detection on re-import and the "older than 30 days" purge set. No state,
 * no clock of their own — `now` is passed in — so both are covered by the
 * JVM tests.
 */
object HistoryFileUtil {

    /** The list must hold strictly MORE than this many files for the purge action to appear. */
    const val PURGE_THRESHOLD = 100

    /** Files strictly older than this (by mtime) are purgeable. */
    const val PURGE_MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000  // 30 days

    /** Lowercase hex digest; used only for content-identity comparisons. */
    fun sha256(bytes: ByteArray): String =
        SHA256().digest(bytes).joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    /**
     * First file of [existing] that is content-identical to [incomingBytes]:
     * equal-size pre-filter (the cheap miss check), then a full SHA-256
     * compare on the size-equal candidates. Null when nothing matches.
     */
    fun findIdentical(existing: List<Path>, incomingBytes: ByteArray): Path? {
        val incomingHash = sha256(incomingBytes)
        return existing.firstOrNull {
            it.length() == incomingBytes.size.toLong() &&
                sha256(it.readBytes()) == incomingHash
        }
    }

    /**
     * Normalizes a combined-view selection: trims, drops blank entries,
     * removes duplicates (first occurrence wins, order kept). The history
     * file names are the selection's stable ids; the same normalization
     * runs on store and on read, so a hand-edited store value can never
     * carry blanks or double entries into the pipeline.
     */
    fun normalizeCombinedSelection(raw: List<String>): List<String> =
        raw.map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /**
     * Files strictly older than [now] - [maxAgeMs] (mtime-based: the dedup
     * refresh touches the same clock, so a re-imported upload is protected
     * for another full window). Newest first, like the history list; an
     * empty result is valid. A connected source's file stays: its next sync
     * would only fetch it again.
     */
    fun purgeCandidates(files: List<Path>, now: Long, maxAgeMs: Long = PURGE_MAX_AGE_MS): List<Path> =
        files
            .filter { it.lastModified() < now - maxAgeMs && !it.name.startsWith(SYNC_FILE_PREFIX) }
            .sortedByDescending { it.lastModified() }

    /** A day in a data line: ISO "2026-03-15" or dotted "15.03.2026". */
    private val DAY = Regex("""(?<![\d.])(?:(\d{4})-(\d{2})-(\d{2})|(\d{2})\.(\d{2})\.(\d{4}))(?![\d])""")

    /** The footer of a statement: the day it was printed, not one it covers. */
    private val PRINTED = Regex("""^\W*(?:Erstellt am|Created on|Generated on)\b""", RegexOption.IGNORE_CASE)

    /**
     * The days a history file covers: the first day on each line after the
     * header, min to max. Only unambiguous formats count (ISO and dotted
     * day.month.year); null = no line carries one (the row shows the
     * provider alone). Bitpanda's header sits below account lines (a birth
     * date, the day the account was opened): what stood above it is dropped.
     */
    fun dateRange(lines: Sequence<String>): Pair<LocalDate, LocalDate>? {
        var first: LocalDate? = null
        var last: LocalDate? = null
        for (line in lines.drop(1)) {
            // An own export's sheet lines carry target and entry days, not rows.
            if (line.startsWith("# balance sheet")) break
            if (line.startsWith("#") || PRINTED.containsMatchIn(line)) continue
            if ("Transaction ID" in line && "Timestamp" in line) {
                first = null
                last = null
                continue
            }
            val m = DAY.find(line) ?: continue
            val g = m.groupValues
            val day = runCatching {
                if (g[1].isNotEmpty()) LocalDate(g[1].toInt(), g[2].toInt(), g[3].toInt())
                else LocalDate(g[6].toInt(), g[5].toInt(), g[4].toInt())
            }.getOrNull() ?: continue
            if (first == null || day < first) first = day
            if (last == null || day > last) last = day
        }
        return if (first != null && last != null) first to last else null
    }
}
