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

    /** The kinds with a random id of which there is one per merchant, row, account, depot, category or instrument: what names it in the line. */
    private val ONE_PER_FIELDS = mapOf(
        "CM" to listOf(2), "FL" to listOf(2), "BK" to listOf(2), "DP" to listOf(2), "OA" to listOf(2), "BG" to listOf(2), "W" to listOf(2, 4),
    )

    private const val CHANGED = "CT"

    /** The core's keys of the merchants an entry names; two spellings with one key are one merchant to it. */
    private const val MERCHANT_KEYS = "MK"
    private const val MERCHANT_MERGE = "MA"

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
        val oneMerchant = mergedMerchants(mine)
        val theirKeys = merchantKeys(file)
        val added = ArrayList<Entry>()
        val newer = ArrayList<Entry>()
        val asked = ArrayList<Conflict>()
        var kept = 0
        for ((key, theirs) in entries(file)) {
            val own = here[key]
            // The core refuses a merge of names that are one already.
            if (theirs.fields[0] == MERCHANT_MERGE && theirKeys[key]?.let { it.size == 2 && oneMerchant(it[0], it[1]) } == true) continue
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
        val merchants = merchantKeys(lines)
        return lines.filter { it.substringBefore(';') in KINDS }.associate { line ->
            val fields = LiabilityLine.splitLine(line)
            val kind = fields[0]
            val id = if (kind == "FI") "-" else fields.getOrElse(1) { "" }
            val key = ONE_PER_FIELDS[kind]?.let { places ->
                merchants["$kind;$id"]?.joinToString(";") ?: places.joinToString(";") { fields.getOrElse(it) { "" } }.lowercase()
            } ?: id
            "$kind;$key" to Entry(line, changed["$kind;$id"] ?: 0L)
        }
    }

    /** `kind;id` -> the merchant keys behind it. */
    private fun merchantKeys(lines: List<String>): Map<String, List<String>> =
        lines.filter { it.startsWith("$MERCHANT_KEYS;") }.map(LiabilityLine::splitLine).filter { it.size > 3 }.associate { "${it[1]};${it[2]}" to it.drop(3) }

    /** Whether two merchant keys are one merchant by the merges in [lines], also through a third name. */
    private fun mergedMerchants(lines: List<String>): (String, String) -> Boolean {
        val groups = HashMap<String, Set<String>>()
        fun groupOf(key: String) = groups[key] ?: setOf(key)
        merchantKeys(lines).filter { it.key.startsWith("$MERCHANT_MERGE;") }.values.forEach { keys ->
            val group = keys.flatMap(::groupOf).toSet()
            group.forEach { groups[it] = group }
        }
        return { a, b -> b in groupOf(a) }
    }

    /** An alert that fired on one device only is no edit, nor is the day an instrument was put on the watchlist or how the merchant was spelled. */
    private fun compared(line: String): String = when (line.substringBefore(';')) {
        "AL" -> LiabilityLine.splitLine(line).take(5).joinToString(";")
        "W" -> LiabilityLine.splitLine(line).filterIndexed { i, _ -> i != 3 }.joinToString(";")
        "CM" -> LiabilityLine.splitLine(line).filterIndexed { i, _ -> i != 2 }.joinToString(";")
        else -> line
    }

    private fun withIdOf(line: String, own: String): String {
        val kind = line.substringBefore(';')
        if (kind !in ONE_PER_FIELDS) return line
        val rest = line.substringAfter(';').substringAfter(';')
        return "$kind;${own.substringAfter(';').substringBefore(';')};$rest"
    }
}
