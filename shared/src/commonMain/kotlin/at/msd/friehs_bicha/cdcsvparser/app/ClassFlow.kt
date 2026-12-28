package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyLink
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyNode
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPosition
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities

/**
 * One asset class of the net worth, opened as a 3-column Sankey: the places
 * it lies at → the class → its positions. The places can hold more than the
 * positions (an amount below zero at another place, an overdrawn account):
 * that part has a node of its own, never scaled away. Pure.
 */
object ClassFlow {

    data class Labels(
        /** The class itself, the node in the middle. */
        val name: String,
        /** What is below zero at another place. */
        val missing: String,
        val overdrawn: String,
        /** A place's shown name. */
        val place: (DepotRow) -> String,
        /** "Other (n)" for the small ones folded into one. */
        val other: (Int) -> String,
    )

    /** The node of what is below zero at another place. */
    const val MISSING = "missing"

    private const val HUB = "hub"
    private const val CENT = 0.005

    /** The classes that lie somewhere; the other assets and the totals do not open. */
    private val OPENS = setOf(SankeyKind.CRYPTO, SankeyKind.STOCKS, SankeyKind.CASH)

    /** The class a tap on [ids] of the composition diagram means: its node, one of its holdings or a band of either. */
    fun kindOf(ids: List<String>): SankeyKind? = ids.firstNotNullOfOrNull { id ->
        val part = id.split(':')
        OPENS.firstOrNull { part[0] in setOf("class", "holding") && it.name == part.getOrNull(1) }
    }

    private fun kindOf(place: DepotRow, p: DepotPosition): SankeyKind = when {
        place.isBank || FiatCash.isFiat(p.currency) -> SankeyKind.CASH
        Securities.isIsin(p.currency) -> SankeyKind.STOCKS
        else -> SankeyKind.CRYPTO
    }

    private class Part(val label: String, val eur: Double)

    /** @return null when no priced position of [kind] lies anywhere */
    fun build(kind: SankeyKind, places: List<DepotRow>, labels: Labels): SankeyModel? {
        val held = places.map { place -> place to place.positions.filter { it.valueEur != null && kindOf(place, it) == kind } }
        val sources = held.map { (place, list) -> Part(labels.place(place), list.sumOf { (it.valueEur ?: 0.0).coerceAtLeast(0.0) }) }
            .filter { it.eur >= CENT }
        val total = sources.sumOf { it.eur }
        if (total <= 0.0) return null
        // A bank account's currency is its name: its money is EUR like the cash at a broker.
        val positions = held.flatMap { (place, list) -> list.map { (if (place.isBank) "EUR" else it.currency) to it } }
            .groupBy({ it.first }, { it.second })
            .map { (currency, list) ->
                Part(if (kind == SankeyKind.STOCKS) list.first().name else currency, list.sumOf { it.valueEur ?: 0.0 })
            }
            .filter { it.eur >= CENT }
        val excess = total - positions.sumOf { it.eur }
        val overdrawn = held
            .sumOf { (place, list) -> list.filter { place.isBank || it.entered }.sumOf { (-(it.valueEur ?: 0.0)).coerceAtLeast(0.0) } }
            .coerceIn(0.0, excess.coerceAtLeast(0.0))
        val ins = folded(sources, total, labels.other).mapIndexed { i, p -> SankeyNode("place:$i", p.label, p.eur, 0, kind) }
        val outs = folded(positions, total, labels.other).mapIndexed { i, p -> SankeyNode("position:$i", p.label, p.eur, 2, kind) } +
            listOfNotNull(
                SankeyNode(MISSING, labels.missing, excess - overdrawn, 2, SankeyKind.OTHER).takeIf { it.value >= CENT },
                SankeyNode("overdrawn", labels.overdrawn, overdrawn, 2, SankeyKind.LIABILITY).takeIf { it.value >= CENT },
            )
        return SankeyModel(
            nodes = ins + SankeyNode(HUB, labels.name, total, 1, SankeyKind.TOTAL) + outs,
            links = ins.map { SankeyLink(it.id, HUB, it.value) } + outs.map { SankeyLink(HUB, it.id, it.value) },
            assetsTotal = total,
        )
    }

    /** The largest first, the ones below the usual share of [total] as one at the end. */
    private fun folded(parts: List<Part>, total: Double, other: (Int) -> String): List<Part> {
        val sorted = parts.sortedByDescending { it.eur }
        val small = sorted.filter { it.eur < total * FlowSankey.MIN_SHARE }
        if (small.size < 2) return sorted
        return sorted - small.toSet() + Part(other(small.size), small.sumOf { it.eur })
    }
}
