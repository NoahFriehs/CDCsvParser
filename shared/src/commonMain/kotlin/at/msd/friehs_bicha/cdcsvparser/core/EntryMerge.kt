package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine

/**
 * The entries of a full copy beside the ones on this device. An entry only
 * the file has may be new there or deleted here: the user is asked. One that
 * differs goes by the later change; without both times the user is asked too.
 */
object EntryMerge {

    /** What a user enters; the core's own notes (latches, found accounts, daily values) stay each device's. */
    val KINDS = setOf(
        "L", "A", "G", "AL", "T", "CM", "MA", "BG", "W", "DD", "QW", "TP", "BK", "FL", "DP", "OA", "GI", "TO", "AK", "FS", "MP", "FI",
    )

    /** The kinds with a random id of which there is one per merchant, row, account or depot: its place in the line. */
    private val ONE_PER_FIELD = mapOf("CM" to 2, "FL" to 2, "BK" to 2, "DP" to 2, "OA" to 2)

    private const val CHANGED = "CT"

    /** [line] as it is to be stored here, [changedMs] = when the file's device changed it, 0 = not known. */
    data class Entry(val line: String, val changedMs: Long) {
        val fields: List<String> get() = LiabilityLine.splitLine(line)
    }

    data class Conflict(val mine: Entry, val file: Entry)

    data class Plan(
        /** Only in the file. */
        val added: List<Entry>,
        /** Changed later in the file: taken without a question. */
        val newer: List<Entry>,
        /** Changed on both sides, and one of them does not say when. */
        val asked: List<Conflict>,
        /** Changed later here: they stay. */
        val kept: Int,
    ) {
        val isEmpty: Boolean get() = added.isEmpty() && newer.isEmpty() && asked.isEmpty()
    }

    /** [mine] and [file] = every line of both sides, as the core's `SHEETOF` writes them. */
    fun plan(mine: List<String>, file: List<String>): Plan {
        val here = entries(mine)
        val added = ArrayList<Entry>()
        val newer = ArrayList<Entry>()
        val asked = ArrayList<Conflict>()
        var kept = 0
        for ((key, theirs) in entries(file)) {
            val own = here[key]
            // Under the id it has here: the core replaces by it.
            val entry = if (own == null) theirs else theirs.copy(line = withIdOf(theirs.line, own.line))
            when {
                own == null -> added += entry
                compared(own.line) == compared(entry.line) -> Unit
                own.changedMs <= 0 || entry.changedMs <= 0 || own.changedMs == entry.changedMs -> asked += Conflict(own, entry)
                entry.changedMs > own.changedMs -> newer += entry
                else -> kept++
            }
        }
        return Plan(added, newer, asked, kept)
    }

    private fun entries(lines: List<String>): Map<String, Entry> {
        val changed = lines.map(LiabilityLine::splitLine).filter { it.size == 4 && it[0] == CHANGED }
            .associate { "${it[1]};${it[2]}" to (it[3].toLongOrNull() ?: 0L) }
        return lines.filter { it.substringBefore(';') in KINDS }.associate { line ->
            val fields = LiabilityLine.splitLine(line)
            val kind = fields[0]
            val id = if (kind == "FI") "-" else fields.getOrElse(1) { "" }
            val key = ONE_PER_FIELD[kind]?.let { fields.getOrNull(it) }?.lowercase() ?: id
            "$kind;$key" to Entry(line, changed["$kind;$id"] ?: 0L)
        }
    }

    /** An alert that fired on one device only is no edit. */
    private fun compared(line: String): String =
        if (line.startsWith("AL;")) LiabilityLine.splitLine(line).take(5).joinToString(";") else line

    private fun withIdOf(line: String, own: String): String {
        val kind = line.substringBefore(';')
        if (kind !in ONE_PER_FIELD) return line
        val rest = line.substringAfter(';').substringAfter(';')
        return "$kind;${own.substringAfter(';').substringBefore(';')};$rest"
    }
}
