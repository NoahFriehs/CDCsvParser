package at.msd.friehs_bicha.cdcsvparser.transactions

import kotlinx.atomicfu.atomic

/**
 * Finds a row again after its id changed: the core draws new ids whenever it
 * reads the files again (an import, the rebuild behind a fast start), while
 * an open screen still holds the old one.
 */
class RowKeys {

    private val keyOf = atomic(emptyMap<Int, String>())

    /** Takes in the rows of a post. */
    fun note(rows: List<Transaction>) {
        // A price post brings the same rows again.
        if (rows.all { it.transactionId in keyOf.value }) return
        val added = HashMap(keyOf.value)
        keyed(rows).forEach { (id, key) -> added[id] = key }
        keyOf.value = added
    }

    /** The ids [ids] have in [rows]; an id nothing is known about stays as it is. */
    fun resolve(ids: Collection<Int>, rows: List<Transaction>): Set<Int> {
        val present = rows.mapTo(HashSet(rows.size)) { it.transactionId }
        val (here, gone) = ids.partition { it in present }
        if (gone.isEmpty()) return here.toSet()
        val known = keyOf.value
        val now by lazy { keyed(rows).associate { (id, key) -> key to id } }
        return here.toSet() + gone.map { id -> known[id]?.let { now[it] } ?: id }
    }

    /** Each row's key: what the file says about it; equal rows are numbered. Card and other rows never share one. */
    private fun keyed(rows: List<Transaction>): List<Pair<Int, String>> {
        val seen = HashMap<String, Int>()
        return rows.map { row ->
            val text = listOf(
                row.isCard, row.date, row.currencyType, row.amount, row.toCurrency, row.toAmount,
                row.transactionType, row.transactionTypeString, row.source, row.description,
            ).joinToString("|")
            val nth = seen[text] ?: 0
            seen[text] = nth + 1
            row.transactionId to "$text#$nth"
        }
    }

    /** After a wipe: the texts of the rows are gone too. */
    fun forget() {
        keyOf.value = emptyMap()
    }

    companion object {
        /** The rows the core posted in this process. */
        val posted = RowKeys()
    }
}
