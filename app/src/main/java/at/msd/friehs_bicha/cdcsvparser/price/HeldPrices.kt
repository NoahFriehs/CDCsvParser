package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities

/**
 * Cached EUR prices of held wallet currencies: coins from the crypto cache,
 * securities (ISIN wallets) from the stock quotes. No network. Every place
 * that values held wallets reads here, so the figures agree with the core.
 */
object HeldPrices {

    fun fromCache(currencies: List<String>): Map<String, Double> {
        val (securities, coins) = currencies.partition(Securities::isIsin)
        val stocks = if (securities.isEmpty()) emptyMap() else StockPriceStore.currentPrices()
        return AssetValue.getInstance().getPricesFromCache(coins) +
            securities.mapNotNull { isin -> stocks[isin]?.let { isin to it } }
    }
}
