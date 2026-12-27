package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyLink
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyNode

/**
 * A period's money as a 3-column Sankey: where it came from (income per
 * partner, money back, "from savings") → the money in → where it went (card
 * and bank spend per category, fees, cash, investing per
 * broker, the saved rest). The parts are the core's `FS` lines of the
 * period's bank months, summed; a part whose sign flipped over the period
 * (a refund over the spend, a payout over the deposits, a negative save)
 * changes side, so both sides stay equal. Pure (JVM-tested).
 */
object FlowSankey {

    /** Localized node labels. */
    data class Labels(
        val moneyIn: String,
        val fromSavings: String,
        val saved: String,
        val fees: String,
        val cash: String,
        /** A partner without a name. */
        val unnamed: String,
        /** A spend category token ("GROCERIES") as its label. */
        val category: (String) -> String,
        /** A broker's source tag ("tr", "mapped:<profile>") as its label. */
        val broker: (String) -> String,
        /** "Other (n)" for the folded small parts of one side. */
        val other: (Int) -> String,
    )

    /** Parts below this share of the money in fold into one "Other" node per side. */
    const val MIN_SHARE = 0.02

    /** Bank spend shows at most this many partners; the rest fold into "Other". */
    const val MAX_PARTNERS = 8

    data class Result(
        val model: SankeyModel,
        /** The money in (= the money out). */
        val moneyInEur: Double,
        /** The part of [moneyInEur] taken out of savings: it did not come in. */
        val fromSavingsEur: Double,
        /** Net moved to own accounts: part of the saved rest, not drawn. */
        val ownEur: Double,
        /** Bank months the period's parts come from. */
        val months: Int,
        /** The brokers drawn on their own, by node id. */
        val brokers: Map<String, Broker> = emptyMap(),
    )

    /** A broker's node: its depot key and what was paid in, negative when more came back. */
    data class Broker(val depot: String, val paidInEur: Double)

    private data class Part(
        val kind: SankeyKind,
        val label: String,
        val eur: Double,
        /** Draw order on the right: spend, fees + cash, investing, other, saved. */
        val group: Int = 0,
        val partner: Boolean = false,
        /** The parts an "Other" node stands for. */
        val count: Int = 1,
        /** The depot key of an investing part. */
        val depot: String? = null,
    )

    /** @return null when the parts hold no money in (no bank month, or an empty one) */
    fun build(flows: List<FlowLines.Flow>, labels: Labels): Result? {
        val ownEur = flows.filter { it.side == FlowLines.Side.OWN }.sumOf { it.eur }
        val summed = flows.filter { it.side != FlowLines.Side.OWN }
            .groupBy { Triple(it.side, it.kind, it.label) }
            .mapValues { (_, list) -> list.sumOf { it.eur } }
            .filterValues { kotlin.math.abs(it) >= 0.005 }
        val ins = mutableListOf<Part>()
        val outs = mutableListOf<Part>()
        for ((key, eur) in summed) {
            val (side, kind, raw) = key
            if (side == FlowLines.Side.IN) {
                val label = raw.ifEmpty { labels.unnamed }
                if (eur > 0) ins += Part(SankeyKind.INCOME, label, eur) else outs += Part(SankeyKind.OTHER, label, -eur, 3)
                continue
            }
            val out: Part = when (kind) {
                FlowLines.FlowKind.CARD -> Part(SankeyKind.SPEND, labels.category(raw), eur)
                // No current core writes it: its bank spend comes by category.
                FlowLines.FlowKind.SPEND -> Part(SankeyKind.SPEND, raw.ifEmpty { labels.unnamed }, eur, partner = true)
                FlowLines.FlowKind.FEE -> Part(SankeyKind.FEES, labels.fees, eur, 1)
                FlowLines.FlowKind.CASH -> Part(SankeyKind.FEES, labels.cash, eur, 1)
                FlowLines.FlowKind.INVEST -> Part(SankeyKind.INVEST, labels.broker(raw), eur, 2, depot = raw)
                FlowLines.FlowKind.SAVE -> Part(SankeyKind.SAVED, labels.saved, eur, 4)
                else -> Part(SankeyKind.OTHER, raw, eur, 3)
            }
            when {
                eur > 0 -> outs += out
                kind == FlowLines.FlowKind.SAVE -> ins += Part(SankeyKind.FROM_SAVINGS, labels.fromSavings, -eur)
                else -> ins += Part(SankeyKind.BACK_IN, out.label, -eur, depot = out.depot)
            }
        }
        val total = ins.sumOf { it.eur }
        if (total <= 0.0) return null

        // Bank spend: the largest partners by name, the rest as one bucket.
        val partners = outs.filter { it.partner }.sortedByDescending { it.eur }
        val overflow = partners.drop(MAX_PARTNERS)
        outs.removeAll(overflow.toSet())
        val shownIns = foldSmall(ins, emptyList(), total, labels)
            .sortedWith(compareBy<Part> { if (it.kind == SankeyKind.FROM_SAVINGS) 2 else if (it.kind == SankeyKind.OTHER) 1 else 0 }.thenByDescending { it.eur })
        val shownOuts = foldSmall(outs, overflow, total, labels)
            .sortedWith(compareBy<Part> { it.group }.thenByDescending { it.eur })

        val nodes = mutableListOf<SankeyNode>()
        val links = mutableListOf<SankeyLink>()
        val hub = "hub"
        shownIns.forEachIndexed { i, p ->
            nodes += SankeyNode("in:$i", p.label, p.eur, 0, p.kind)
            links += SankeyLink("in:$i", hub, p.eur)
        }
        nodes += SankeyNode(hub, labels.moneyIn, total, 1, SankeyKind.TOTAL)
        shownOuts.forEachIndexed { i, p ->
            nodes += SankeyNode("out:$i", p.label, p.eur, 2, p.kind)
            links += SankeyLink(hub, "out:$i", p.eur)
        }
        val brokers = buildMap {
            shownIns.forEachIndexed { i, p -> p.depot?.let { put("in:$i", Broker(it, -p.eur)) } }
            shownOuts.forEachIndexed { i, p -> p.depot?.let { put("out:$i", Broker(it, p.eur)) } }
        }
        val fromSavings = ins.filter { it.kind == SankeyKind.FROM_SAVINGS }.sumOf { it.eur }
        return Result(SankeyModel(nodes, links, total), total, fromSavings, ownEur, flows.map { it.month }.distinct().size, brokers)
    }

    /**
     * [parts] with the ones below [MIN_SHARE] of [total] (and [extra]) as one
     * "Other" node - when at least two parts go into it. The saved rest and
     * "from savings" always show.
     */
    private fun foldSmall(parts: List<Part>, extra: List<Part>, total: Double, labels: Labels): List<Part> {
        val small = parts.filter {
            it.eur < total * MIN_SHARE && it.kind != SankeyKind.SAVED && it.kind != SankeyKind.FROM_SAVINGS
        }
        val folded = small + extra
        val count = folded.sumOf { it.count }
        if (count < 2) return parts + extra
        return parts - small.toSet() + Part(SankeyKind.OTHER, labels.other(count), folded.sumOf { it.eur }, 3, count = count)
    }
}
