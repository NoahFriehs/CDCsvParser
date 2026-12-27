package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog

/**
 * Counts the core lines a [reader] knows by their kind but could not read: the core and the app
 * disagree on the format, and the figure would be missing without a word. Never the content.
 */
internal class DroppedLines(private val reader: String) {
    private val counts = LinkedHashMap<String, Int>()

    /** [fits] as it is; false counts a dropped line of [kind]. */
    fun fits(kind: String, fits: Boolean): Boolean {
        if (!fits) counts[kind] = (counts[kind] ?: 0) + 1
        return fits
    }

    /** [value] as it is; null counts a dropped line of [kind]. */
    fun <T : Any> read(kind: String, value: T?): T? = value.also { fits(kind, it != null) }

    fun report() {
        if (counts.isNotEmpty()) onDropped(reader, counts)
    }

    companion object {
        /** A seam for tests. */
        internal var onDropped: (String, Map<String, Int>) -> Unit = { reader, counts ->
            FileLog.w("DroppedLines", "$reader: could not read ${counts.entries.joinToString { "${it.value} x ${it.key}" }}")
        }
    }
}
