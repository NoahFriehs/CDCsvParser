package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyLink
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyNode
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number

/**
 * What a period's money did at one broker or exchange, as a 3-column Sankey:
 * paid in, sales and cash from earlier → the depot → each asset bought, the
 * cash the user knows is there, and the rest: trades no imported file holds.
 * The buys of a period are not its deposits: the difference is named on the
 * side it belongs to, never stretched away. Pure.
 */
object DepotFlow {

    /** One asset's trades against money at the depot, both amounts positive. */
    data class Trade(val currency: String, val boughtEur: Double, val soldEur: Double)

    /** [unrated] = trades in another currency without a EUR rate, left out; [taxEur] = the KESt taken from the cash there. */
    data class Trades(val list: List<Trade>, val unrated: Int, val taxEur: Double = 0.0)

    data class Labels(
        val depot: String,
        val paidIn: String,
        val paidOut: String,
        val sales: String,
        val earlierCash: String,
        val unassigned: String,
        /** The cash the user knows is there. */
        val balance: String,
        /** The tax the broker withheld from the cash. */
        val tax: String,
        /** An asset code as its name. */
        val asset: (String) -> String,
        /** "Other (n)" for the small buys folded into one. */
        val other: (Int) -> String,
    )

    private const val HUB = "hub"

    /** The node of the rest: trades not imported, or cash nobody entered. */
    const val REST = "rest"

    /** Below this an amount is a rounding rest. */
    private const val CENT = 0.005

    fun query(from: YearMonth, to: YearMonth, depot: String): String = "FLOWBUYS;${iso(from)};${iso(to)};${LiabilityLine.escapeField(depot)}"

    private fun iso(m: YearMonth) = "${m.year}-${m.month.number.toString().padStart(2, '0')}"

    /** The `FB;<asset>;<bought>;<sold>;<buys>;<sales>` lines, the `FB;-;<n>` left out and the `FT;<eur>` of taxes. */
    fun parse(lines: List<String>): Trades {
        val dropped = DroppedLines("DepotFlow")
        var unrated = 0
        var tax = 0.0
        val trades = lines.mapNotNull { line ->
            val f = LiabilityLine.splitLine(line)
            if (f[0] == "FT") {
                dropped.read("FT", f.getOrNull(1)?.toDoubleOrNull())?.let { tax = it }
                return@mapNotNull null
            }
            if (f[0] != "FB") return@mapNotNull null
            if (f.size == 3 && f[1] == "-") {
                unrated = f[2].toIntOrNull() ?: 0
                return@mapNotNull null
            }
            val bought = f.getOrNull(2)?.toDoubleOrNull()
            val sold = f.getOrNull(3)?.toDoubleOrNull()
            dropped.read("FB", if (f.size == 6 && bought != null && sold != null) Trade(f[1], bought, sold) else null)
        }
        dropped.report()
        return Trades(trades, unrated, tax)
    }

    /**
     * [paidInEur] = what the period paid in at the depot, negative when more
     * was paid out. [balanceEur] = the cash there at the period's end, null =
     * not known; [taxEur] = the tax taken from it. @return null when nothing is known to have happened there
     */
    fun build(paidInEur: Double, trades: List<Trade>, labels: Labels, balanceEur: Double? = null, taxEur: Double = 0.0): SankeyModel? {
        if (trades.isEmpty() && balanceEur == null && taxEur < CENT) return null
        val bought = trades.filter { it.boughtEur >= CENT }.sortedByDescending { it.boughtEur }
        val sold = trades.sumOf { it.soldEur }
        val ins = mutableListOf<SankeyNode>()
        val outs = mutableListOf<SankeyNode>()
        fun source(label: String, eur: Double, kind: SankeyKind) {
            if (eur >= CENT) ins += SankeyNode("in:${ins.size}", label, eur, 0, kind)
        }
        fun target(label: String, eur: Double, kind: SankeyKind) {
            if (eur >= CENT) outs += SankeyNode("out:${outs.size}", label, eur, 2, kind)
        }
        val balance = balanceEur?.coerceAtLeast(0.0) ?: 0.0
        // More there than the period explains was there before it.
        val rest = paidInEur + sold - bought.sumOf { it.boughtEur } - taxEur - balance
        source(labels.paidIn, paidInEur, SankeyKind.INCOME)
        source(labels.sales, sold, SankeyKind.BACK_IN)
        source(labels.earlierCash, -rest, SankeyKind.CASH)
        val total = ins.sumOf { it.value }
        if (total <= 0.0) return null
        val small = bought.filter { it.boughtEur < total * FlowSankey.MIN_SHARE }.takeIf { it.size > 1 }.orEmpty()
        for (t in bought - small.toSet()) {
            target(labels.asset(t.currency), t.boughtEur, if (Securities.isIsin(t.currency)) SankeyKind.STOCKS else SankeyKind.CRYPTO)
        }
        target(labels.other(small.size), small.sumOf { it.boughtEur }, SankeyKind.OTHER)
        target(labels.paidOut, -paidInEur, SankeyKind.OTHER)
        target(labels.tax, taxEur, SankeyKind.FEES)
        target(labels.balance, balance, SankeyKind.CASH)
        if (rest >= CENT) outs += SankeyNode(REST, labels.unassigned, rest, 2, SankeyKind.OTHER)
        val hub = SankeyNode(HUB, labels.depot, total, 1, SankeyKind.TOTAL)
        return SankeyModel(
            nodes = ins + hub + outs,
            links = ins.map { SankeyLink(it.id, HUB, it.value) } + outs.map { SankeyLink(HUB, it.id, it.value) },
            assetsTotal = total,
        )
    }
}
