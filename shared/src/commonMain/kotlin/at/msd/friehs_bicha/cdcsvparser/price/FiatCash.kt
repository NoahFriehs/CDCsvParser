package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities

/**
 * Fiat cash wallets. The core books fiat in its own currency where no
 * rate existed at import (a BlockPit trade against USD, an unconverted
 * sale), so a USD wallet is cash, not an unpriced coin: valued at the
 * cached `<CUR>EUR=X` rate the core's conversion also uses.
 */
object FiatCash {
    /** The core's fiat table (`BaseTransaction::isFiatCurrency`); a JVM test fails when the two differ. */
    val CODES = setOf("EUR", "USD", "GBP", "CHF", "JPY", "CNY", "CAD", "AUD", "NZD")

    /** EUR per unit of a non-EUR currency from the stock-quote FX cache; a seam for JVM tests. */
    internal var rateLookup: (String) -> Double? = { code ->
        runCatching { StockPriceStore.fxRate(code)?.first }.getOrNull()
    }

    /** Daily EUR closes of a non-EUR currency from the FX cache; a seam for JVM tests. */
    internal var dailyLookup: (String) -> List<Pair<Long, Double>>? = { code ->
        runCatching { StockPriceStore.fxRate(code)?.second }.getOrNull()
    }

    fun isFiat(currency: String): Boolean = currency in CODES

    /** What the coin providers are asked for: no security, and no foreign cash (its rate comes from the FX cache). */
    fun coinsOf(symbols: Collection<String>): List<String> =
        symbols.filterNot { Securities.isIsin(it) || it != "EUR" && isFiat(it) }

    /**
     * The daily EUR closes of foreign fiat [currency] (ascending UTC epoch
     * days) from the FX cache; null = EUR (face value), not fiat, or none cached.
     */
    fun dailyEur(currency: String): List<Pair<Long, Double>>? =
        if (currency == "EUR" || !isFiat(currency)) {
            null
        } else {
            dailyLookup(currency)?.takeIf { it.isNotEmpty() }
        }

    /** EUR per one unit of fiat [currency]; null = not fiat, or no rate cached yet. */
    fun eurPerUnit(currency: String): Double? = when {
        currency == "EUR" -> 1.0
        !isFiat(currency) -> null
        else -> rateLookup(currency)?.takeIf { it.isFinite() && it > 0.0 }
    }
}
