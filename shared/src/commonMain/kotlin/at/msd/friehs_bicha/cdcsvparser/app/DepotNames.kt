package at.msd.friehs_bicha.cdcsvparser.app

/**
 * The user's names for depots (sheet kind "DP"). Two depots with one name are
 * one place; a name that is another depot's key joins that one. The core
 * applies them everywhere a depot shows; the tax keeps the places apart.
 */
object DepotNames {

    const val KIND = "DP"

    /** [depot] = the core's key ("kraken", "Bitcoin Cold"). */
    data class Entry(val id: String, val depot: String, val name: String)

    /** One id per depot: a second name replaces the first. */
    fun idOf(depot: String): String = "dp-" + depot.hashCode().toUInt().toString(16)

    fun line(depot: String, name: String): String =
        "$KIND;${idOf(depot)};${LiabilityLine.escapeField(depot)};${LiabilityLine.escapeField(name)}"

    fun parse(line: String): Entry? {
        val f = LiabilityLine.splitLine(line)
        return if (f.size == 4 && f[0] == KIND) Entry(f[1], f[2], f[3]) else null
    }

    /** The `DN;<key>;<shown>` lines of the `DEPOTNAMES` query: depot key to the name it shows under. */
    fun shownNames(lines: List<String>): Map<String, String> = lines.mapNotNull { line ->
        val f = LiabilityLine.splitLine(line)
        if (f.size == 3 && f[0] == "DN") f[1] to f[2] else null
    }.toMap()

    /** The keys that show as [shown]: the depot itself and the ones joined to it. */
    fun members(shown: String, names: Map<String, String>): List<String> = names.filterValues { it == shown }.keys.sorted()

    /** The member whose own name [typed] is: its stored rename has to go. null = none. */
    fun backToItself(members: List<String>, typed: String, others: Map<String, String>): String? =
        nameFor(typed, others)?.takeIf { it in members }

    /**
     * What to store so that [members] show as [typed]. A text that is another
     * depot's label ([others]: label to the name it shows under) joins that one,
     * however it is spelled.
     */
    fun linesFor(members: List<String>, typed: String, others: Map<String, String>): List<String> {
        val name = nameFor(typed, others) ?: return emptyList()
        return members.filter { it != name }.map { line(it, name) }
    }

    /** The name to store for [typed]; null = nothing typed. */
    private fun nameFor(typed: String, others: Map<String, String>): String? {
        val text = typed.trim().ifEmpty { return null }
        return others.entries.firstOrNull { it.key.equals(text, ignoreCase = true) }?.value ?: text
    }
}
