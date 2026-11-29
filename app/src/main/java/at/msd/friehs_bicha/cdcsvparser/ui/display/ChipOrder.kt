package at.msd.friehs_bicha.cdcsvparser.ui.display

/**
 * Order of the All-Transactions currency chips: the EUR value held per
 * symbol, largest first. Pure (JVM testable).
 */
object ChipOrder {

    /** One wallet's final balance; [eurDenominated] = already EUR (card buckets, EUR). */
    data class Holding(val symbol: String, val amount: Double, val eurDenominated: Boolean = false)

    /**
     * EUR value per symbol (sum over wallets). A symbol with no known
     * price (no cache entry of any age, no static baseline) is left out
     * — it sorts into the unpriced tail. Fiat other than EUR is priced
     * like any symbol, by its last-known rate.
     */
    fun valueBySymbol(holdings: List<Holding>, prices: Map<String, Double>): Map<String, Double> {
        val values = LinkedHashMap<String, Double>()
        for (h in holdings) {
            val eur = when {
                h.eurDenominated -> h.amount
                else -> prices[h.symbol]?.takeIf { it.isFinite() }?.let { it * h.amount } ?: continue
            }
            values[h.symbol] = (values[h.symbol] ?: 0.0) + eur
        }
        return values
    }

    /**
     * [currencies] ordered by [values] descending (ties by symbol), then
     * the symbols without a value alphabetically; capped at [max].
     */
    fun order(currencies: Collection<String>, values: Map<String, Double>, max: Int): List<String> {
        val (priced, unpriced) = currencies.distinct().partition { it in values }
        val byValue = priced.sortedWith(
            compareByDescending<String> { values.getValue(it) }.thenBy { it }
        )
        return (byValue + unpriced.sorted()).take(max)
    }
}
