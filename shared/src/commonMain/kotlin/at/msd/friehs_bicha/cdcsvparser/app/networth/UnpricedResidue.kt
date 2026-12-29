package at.msd.friehs_bicha.cdcsvparser.app.networth

import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet

/**
 * What a total leaves out: held coins / securities no price source answered
 * for (the core counts them as 0) and cash without an exchange rate. The
 * total itself stays as it is; the residue is shown next to it, so a
 * missing price never reads as a real 0 €.
 */
object UnpricedResidue {

    /**
     * [symbols] = held currencies without a price (sorted); [costEur] = their
     * cost basis (each clamped at 0) - the only EUR figure known for them;
     * [unratedCash] = formatted cash amounts without a rate.
     */
    data class Residue(
        val symbols: List<String>,
        val costEur: Double,
        val unratedCash: List<String>,
    ) {
        val isEmpty: Boolean get() = symbols.isEmpty() && unratedCash.isEmpty()
    }

    val EMPTY = Residue(emptyList(), 0.0, emptyList())

    /** [prices] holds a price of [symbol]: an answer of 0 says that no source has one. */
    fun priced(prices: Map<String, Double>, symbol: String): Boolean = (prices[symbol] ?: 0.0) > 0.0

    /**
     * The residue of [wallets] under [prices] (the held-price answers; a
     * missing key or a 0.0 answer = no price). Cards, outside
     * wallets, fiat cash and closed positions need no price.
     */
    fun of(wallets: List<Wallet>, prices: Map<String, Double>, unratedCash: List<String>): Residue {
        val unpriced = wallets
            .filter { !it.isCard && !it.isOutsideWallet && !FiatCash.isFiat(it.currencyType) }
            .filter { kotlin.math.abs(it.amount) > 1e-9 && !priced(prices, it.currencyType) }
            .groupBy { it.currencyType }
        val cost = unpriced.values.sumOf { ws -> ws.sumOf { it.moneySpent.toDouble() }.coerceAtLeast(0.0) }
        return Residue(unpriced.keys.sorted(), cost, unratedCash)
    }
}
