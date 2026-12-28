package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.util.randomId

/**
 * The entries of a full copy beside the ones on this device. An entry only
 * the file has is new there, and the user is asked; one deleted or declined
 * here is left out unless the file's device changed it later. One that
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

    /** `NW;<kind>;<hash of the key>;<ms>`: deleted or declined on this device. The core keeps it and does not read the hash. */
    private const val UNWANTED = "NW"

    /** The core's keys of the merchants an entry names; two spellings with one key are one merchant to it. */
    private const val MERCHANT_KEYS = "MK"
    private const val MERCHANT_MERGE = "MA"

    /** [line] as it is to be stored here, [changedMs] = when the file's device changed it, 0 = not known. */
    data class Entry(val line: String, val changedMs: Long) {
        val fields: List<String> get() = LiabilityLine.splitLine(line)

        /** `kind;key` that names this entry on every device; not part of what it says, so two equal entries may differ in it. */
        internal var key: String = ""

        internal fun withId(id: String): Entry =
            copy(line = "${line.substringBefore(';')};$id;${line.substringAfter(';').substringAfter(';')}").also { it.key = key }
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
        /** Only in the file, but deleted or declined here since. */
        val unwanted: List<Entry> = emptyList(),
    ) {
        val isEmpty: Boolean get() = added.isEmpty() && newer.isEmpty() && asked.isEmpty() && unwanted.isEmpty()
    }

    /** [mine] and [file] = every line of both sides, as the core's `SHEETOF` writes them. */
    fun plan(mine: List<String>, file: List<String>): Plan {
        val here = entries(mine)
        val there = entries(file)
        val hereById = here.entries.filter { it.value.fields[0] in ONE_PER_FIELDS }.associateBy { it.value.kindId }
        val oneMerchant = mergedMerchants(mine)
        val theirKeys = merchantKeys(file)
        val added = ArrayList<Entry>()
        val newer = ArrayList<Entry>()
        val asked = ArrayList<Conflict>()
        val unwanted = ArrayList<Entry>()
        val notes = mine.filter { it.startsWith("$UNWANTED;") }.map(LiabilityLine::splitLine).filter { it.size == 4 }
            .associate { "${it[1]};${it[2]}" to (it[3].toLongOrNull() ?: 0L) }
        var kept = 0
        for ((key, theirs) in there) {
            val sameId = hereById[theirs.kindId]
            // Renamed on one of the two: the core replaces by the id, so it is that entry and no new one.
            val own = here[key] ?: sameId?.takeIf { it.key !in there }?.value
            // The core refuses a merge of names that are one already.
            if (theirs.fields[0] == MERCHANT_MERGE && theirKeys[key]?.let { it.size == 2 && oneMerchant(it[0], it[1]) } == true) continue
            // Under the id it has here: the core replaces by it.
            val entry = when {
                theirs.fields[0] !in ONE_PER_FIELDS -> theirs
                own != null -> theirs.withId(own.fields[1])
                // Another entry has that id here, and is to stay.
                sameId != null -> theirs.withId(randomId())
                else -> theirs
            }
            when {
                own == null -> if ((notes[noteOf(entry)] ?: -1L) >= entry.changedMs) unwanted += entry else added += entry
                compared(own.line) == compared(entry.line) -> Unit
                own.changedMs <= 0 || entry.changedMs <= 0 || own.changedMs == entry.changedMs -> asked += Conflict(own, entry)
                entry.changedMs > own.changedMs -> newer += entry
                else -> kept++
            }
        }
        return Plan(added, newer, asked, kept, unwanted)
    }

    /** `kind;hash`: what the core notes of an entry that is not wanted. Hashed: a deleted name or IBAN must not stay readable. */
    fun noteOf(entry: Entry): String = entry.key.let { "${it.substringBefore(';')};${HistoryFileUtil.sha256(it.encodeToByteArray()).take(NOTE_LENGTH)}" }

    /** The entry a delete key (kind + id) names among [lines]; null = none a copy could bring back. */
    fun entryOf(lines: List<String>, kindId: String): Entry? =
        entries(lines).values.filter { it.fields[0] + it.fields.getOrElse(1) { "" } == kindId }.maxByOrNull { it.fields[0].length }

    private const val NOTE_LENGTH = 32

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
            // Two devices can merge the same names, in any order, under an id each.
            val name = merchants["$kind;$id"]?.takeIf { kind == MERCHANT_MERGE }?.sorted()?.joinToString(";") ?: key
            "$kind;$key" to Entry(line, changed["$kind;$id"] ?: 0L).also { it.key = "$kind;$name" }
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

    private val Entry.kindId: String get() = fields.let { it[0] + ";" + it.getOrElse(1) { "" } }
}
