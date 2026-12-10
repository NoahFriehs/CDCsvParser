package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities

/**
 * Cached EUR prices of held wallet currencies: coins from the crypto cache,
 * securities (ISIN wallets) from the stock quotes, fiat cash at its FX rate.
 * No network. Every place that values held wallets reads here, so the
 * figures agree with the core.
 */
object HeldPrices {

    fun fromCache(currencies: List<String>): Map<String, Double> {
        val (fiat, assets) = currencies.partition(FiatCash::isFiat)
        val cash = fiat.mapNotNull { code -> FiatCash.eurPerUnit(code)?.let { code to it } }
        val (securities, coins) = assets.partition(Securities::isIsin)
        val stocks = if (securities.isEmpty()) emptyMap() else StockPriceStore.currentPrices()
        val coinPrices = if (coins.isEmpty()) emptyMap() else AssetValue.getInstance().getPricesFromCache(coins)
        return coinPrices + securities.mapNotNull { isin -> stocks[isin]?.let { isin to it } } + cash
    }
}
