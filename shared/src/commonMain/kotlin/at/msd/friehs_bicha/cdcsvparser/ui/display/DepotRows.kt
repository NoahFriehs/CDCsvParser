package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.app.DroppedLines
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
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
) {
    /** More left the place than its rows brought in: rows are missing. */
    val incomplete: Boolean get() = amount < 0.0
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
    val closed: Boolean get() = !isBank && positions.none { it.amount > 0.0 }
}

/**
 * The places of [holdings] and the bank accounts among [wallets], which also
 * give each asset its name, its page and its value: what a place holds is
 * worth its share of the position. The closed places come last.
 */
fun depotRows(holdings: List<DepotHolding>, wallets: List<WalletRow>, unitPrice: (String) -> Double): List<DepotRow> {
    val held = wallets.filter { !it.isOutside && !it.isCard }.associateBy { it.currencyType }
    val places = holdings.groupBy { it.depot }.map { (depot, list) ->
        val positions = list.filter { it.amount != 0.0 }.mapNotNull { h ->
            val wallet = held[h.currency] ?: return@mapNotNull null
            DepotPosition(wallet.walletId, h.currency, wallet.title ?: wallet.name, h.amount, valueOf(h, wallet, unitPrice))
        }
        DepotRow(depot, positions.sortedByDescending { it.valueEur ?: 0.0 })
    }
    val accounts = wallets.filter { it.isBank }.map { w ->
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
