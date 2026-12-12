package at.msd.friehs_bicha.cdcsvparser.core

/** The balance-sheet section of the core's own CSV export (between its two markers). */
object OwnExportSheet {

    private const val MARKER = "# balance sheet"
    private const val END = "# exported "

    /** The section's non-blank lines; empty when the text has no section. */
    fun lines(export: String): List<String> {
        val all = export.lines().map { it.trimEnd('\r') }
        val start = all.indexOf(MARKER)
        if (start < 0) return emptyList()
        return all.drop(start + 1).takeWhile { !it.startsWith(END) }.filter { it.isNotBlank() }
    }
}
