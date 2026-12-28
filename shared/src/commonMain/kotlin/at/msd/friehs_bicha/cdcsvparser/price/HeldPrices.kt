package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities

/**
 * A held position's price with what a bare number does not say. [asOfMs] =
 * when it was one: the fetch, or the end of a close's day; null = no moment
 * (a currency's own unit, the built-in table).
 */
data class HeldQuote(val eur: Double, val asOfMs: Long?, val source: Source) {
    enum class Source {
        /** From a provider, of any age. */
        LIVE,

        /** The last daily close of the history pass. */
        CLOSE,

        /** The snapshot built into the app: old by nature. */
        TABLE,

        /** EUR itself. */
        UNIT,
    }
}

/**
 * Cached EUR prices of held wallet currencies: coins from the crypto cache,
 * securities (ISIN wallets) from the stock quotes, fiat cash at its FX rate.
 * No network. Every place that values held wallets reads here, so the
 * figures agree with the core.
 */
object HeldPrices {

    /** The plain numbers of [quotes]. */
    fun fromCache(currencies: List<String>): Map<String, Double> = quotes(currencies).mapValues { it.value.eur }

    /** A missing key = no price known. */
    fun quotes(currencies: List<String>): Map<String, HeldQuote> {
        val (fiat, assets) = currencies.partition(FiatCash::isFiat)
        val cash = fiat.mapNotNull { code ->
            FiatCash.eurPerUnit(code)?.let { rate ->
                code to if (code == "EUR") HeldQuote(rate, null, HeldQuote.Source.UNIT) else HeldQuote(rate, StockPriceStore.fxFetchedMs(code), HeldQuote.Source.LIVE)
            }
        }
        val (securities, coins) = assets.partition(Securities::isIsin)
        val stocks = if (securities.isEmpty()) emptyMap() else StockPriceStore.currentQuotes()
        val coinPrices = if (coins.isEmpty()) emptyMap() else AssetValue.getInstance().getQuotesFromCache(coins)
        return coinPrices + securities.mapNotNull { isin -> stocks[isin]?.let { isin to it } } + cash
    }
}
