package at.msd.friehs_bicha.cdcsvparser.core

/** The balance-sheet section of the core's own CSV export (between its two markers). */
object OwnExportSheet {

    private const val MARKER = "# balance sheet"
    private const val END = "# exported "
    private const val FILE_ACCOUNTS = "XA;"

    /** The section's non-blank lines; empty when the text has no section. */
    fun lines(export: String): List<String> {
        val all = export.lines().map { it.trimEnd('\r') }
        val start = all.indexOf(MARKER)
        if (start < 0) return emptyList()
        return all.drop(start + 1).takeWhile { !it.startsWith(END) }.filter { it.isNotBlank() }
    }

    /** The [lines] a person entered; the core's own notes about a file (`XA`, the accounts it names) are none. */
    fun userEntries(export: String): List<String> = lines(export).filterNot { it.startsWith(FILE_ACCOUNTS) }

    /** The export without its section: what a rebuild reads, whose own sheet is newer. */
    fun rowsOnly(lines: List<String>): List<String> {
        val start = lines.indexOfFirst { it.trimEnd('\r') == MARKER }
        return if (start < 0) lines else lines.take(start) + lines.drop(start).filter { it.startsWith(END) }
    }
}
