package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.DepotCashLine
import at.msd.friehs_bicha.cdcsvparser.app.DroppedLines
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlin.math.abs

/** What one place (an exchange, a broker, a wallet address) holds of one asset, from the core's `DEPOTS` lines. */
data class DepotHolding(val depot: String, val currency: String, val amount: Double, val rows: Int)

/** The `DEP;<depot>;<coin>;<balance>;<rows>;<first day>;<last day>` lines; bad ones are skipped. */
fun parseDepotHoldings(lines: List<String>): List<DepotHolding> {
    val dropped = DroppedLines("DepotRows")
    val out = lines.mapNotNull { line ->
        val f = LiabilityLine.splitLine(line)
        if (f[0] != "DEP") return@mapNotNull null
        val amount = f.getOrNull(3)?.toDoubleOrNull()
        val rows = f.getOrNull(4)?.toIntOrNull()
        dropped.read("DEP", if (f.size == 7 && amount != null && rows != null) DepotHolding(f[1], f[2], amount, rows) else null)
    }
    dropped.report()
    return out
}

/** One asset at a place; [walletId] = its position's page. */
data class DepotPosition(
    val walletId: Int,
    val currency: String,
    val name: String,
    val amount: Double,
    /** null = no price known. */
    val valueEur: Double?,
    /** The cash the user entered: below zero it is overdrawn, no row is missing. */
    val entered: Boolean = false,
) {
    /** More left the place than its rows brought in: rows are missing. */
    val incomplete: Boolean get() = amount < 0.0 && !entered
}

/** A place and what it holds, the largest value first. */
data class DepotRow(
    /** The core's depot key, or a bank account's name. */
    val depot: String,
    val positions: List<DepotPosition>,
    val isBank: Boolean = false,
) {
    /** The priced positions; an incomplete one counts nothing: its asset lies elsewhere. */
    val valueEur: Double get() = positions.sumOf { p -> p.valueEur?.takeIf { isBank || !p.incomplete } ?: 0.0 }

    val unpriced: Int get() = positions.count { !it.incomplete && it.valueEur == null }

    /** Nothing is held here any more. */
    val closed: Boolean get() = !isBank && positions.none { it.amount > 0.0 || it.entered && it.amount != 0.0 }
}

/**
 * The places of [holdings] and the bank accounts among [wallets], which also
 * give each asset its name, its page and its value: what a place holds is
 * worth its share of the position. The closed places come last.
 */
fun depotRows(holdings: List<DepotHolding>, wallets: List<WalletRow>, unitPrice: (String) -> Double): List<DepotRow> {
    val held = wallets.filter { !it.isOutside && !it.isCard }.associateBy { it.currencyType }
    val entered = wallets.mapNotNull { w -> DepotCashLine.depotOf(w.currencyType)?.let { it to w } }
        .groupBy({ it.first }, { it.second })
    val places = (holdings.map { it.depot } + entered.keys).distinct().map { depot ->
        val list = holdings.filter { it.depot == depot }
        val positions = list.filter { it.amount != 0.0 }.mapNotNull { h ->
            val wallet = held[h.currency] ?: return@mapNotNull null
            DepotPosition(wallet.walletId, h.currency, wallet.title ?: wallet.name, h.amount, valueOf(h, wallet, unitPrice))
        }
        // The cash the user entered lies there like any position.
        val cash = entered[depot].orEmpty().map { DepotPosition(it.walletId, "EUR", "EUR", it.assetValue, it.assetValue, entered = true) }
        DepotRow(depot, (positions + cash).sortedByDescending { it.valueEur ?: 0.0 })
    }
    val accounts = wallets.filter { it.isBank && DepotCashLine.depotOf(it.currencyType) == null }.map { w ->
        DepotRow(w.name, listOf(DepotPosition(w.walletId, w.currencyType, w.name, w.assetValue, w.assetValue)), isBank = true)
    }
    return (places + accounts).sortedWith(compareBy<DepotRow> { it.closed }.thenByDescending { it.valueEur })
}

/**
 * What the places hold together above the positions themselves, EUR: an
 * amount below zero at one place was spent there but arrived at another one
 * in the export, so it is listed twice.
 */
fun depotExcessEur(rows: List<DepotRow>): Double =
    rows.filter { !it.isBank }.sumOf { d -> d.positions.sumOf { p -> if (p.incomplete) -(p.valueEur ?: 0.0) else 0.0 } }

private fun valueOf(h: DepotHolding, wallet: WalletRow, unitPrice: (String) -> Double): Double? = when {
    // Two places can cancel out: the position is 0, each place is not.
    abs(wallet.amountValue) < RESIDUE -> unitPrice(h.currency).takeIf { it > 0.0 }?.let { it * h.amount }
    wallet.unpriced -> null
    else -> wallet.assetValue * (h.amount / wallet.amountValue)
}

/** Where the asset [currency] lies, the largest amount first; places it left are not listed. */
fun placesOf(currency: String, holdings: List<DepotHolding>): List<DepotHolding> =
    holdings.filter { it.currency == currency && it.amount != 0.0 }.sortedByDescending { it.amount }

private const val RESIDUE = 1e-9

/** One asset at one place: its rows, what lies there and what its trades there cost, from the core's `DEPOTROWS` lines. */
data class DepotPart(
    val currency: String,
    val depot: String,
    val rowIds: Set<Int>,
    val amount: Double,
    val boughtEur: Double,
    val soldEur: Double,
    /** More than buys and sales changed the amount (a transfer, a reward): the trades are not its whole cost. */
    val moved: Boolean,
)

fun depotRowsQuery(currency: String, depot: String): String =
    "DEPOTROWS;${LiabilityLine.escapeField(currency)};${LiabilityLine.escapeField(depot)}"

/** `DS;<amount>;<bought>;<sold>;<moved 0|1>`, then `DR;<row id>` per row; null = the place never held the asset. */
fun parseDepotPart(currency: String, depot: String, lines: List<String>): DepotPart? {
    val dropped = DroppedLines("DepotPart")
    val head = lines.firstOrNull { it.startsWith("DS;") }?.split(';') ?: return null
    val (amount, bought, sold) = listOf(1, 2, 3).map { head.getOrNull(it)?.toDoubleOrNull() }
    val ids = lines.filter { it.startsWith("DR;") }.mapNotNull { dropped.read("DR", it.substring(3).toIntOrNull()) }.toSet()
    val part = if (head.size == 5 && amount != null && bought != null && sold != null) {
        DepotPart(currency, depot, ids, amount, bought, sold, moved = head[4] != "0")
    } else {
        null
    }
    return dropped.read("DS", part).also { dropped.report() }
}

/**
 * This position as far as it lies at [part]'s place, worth [valueEur] (null =
 * no price). Cost and profit only where its trades there are the whole story:
 * a moved coin brings a cost no row of the place tells.
 */
fun WalletRow.atDepot(part: DepotPart, valueEur: Double?): WalletRow {
    val empty = abs(part.amount) < RESIDUE
    val incomplete = part.amount < 0.0 && !empty
    val value = if (empty) 0.0 else valueEur.takeIf { !incomplete }
    val holding = this.part == WalletPart.CRYPTO || this.part == WalletPart.SECURITIES
    val cost = part.boughtEur - part.soldEur
    val pnl = if (holding && !part.moved && !incomplete && value != null) value - cost else null
    val base = if (empty) part.boughtEur else cost
    val percent = pnl?.takeIf { base > 0.0 }?.let { it / base * 100.0 }
    return copy(
        incompleteHistory = incomplete,
        amountText = StringHelper.formatAmountToString(part.amount, 5, currencyType),
        assetValueText = value?.let { (if (priceEstimated) APPROX_PREFIX else "") + StringHelper.formatAmountToString(it) } ?: UNKNOWN_VALUE,
        percentText = percent?.let { StringHelper.formatAmountToString(it, 2, "%", true) },
        trend = when {
            pnl == null || pnl == 0.0 -> ProfitTrend.NEUTRAL
            pnl > 0.0 -> ProfitTrend.POSITIVE
            else -> ProfitTrend.NEGATIVE
        },
        transactionCount = part.rowIds.size,
        amountValue = part.amount,
        assetValue = value ?: 0.0,
        percentProfit = percent,
        costEur = if (pnl != null) cost else 0.0,
        pnlEur = pnl,
        unpriced = value == null,
        costUnknown = false,
        costEstimated = false,
    )
}
