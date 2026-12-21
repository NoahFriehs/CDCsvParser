package at.msd.friehs_bicha.cdcsvparser.app

import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore

/** The daily EUR rates of every currency in [needs]' FX lines (fetched when missing; blocking). */
fun fxRatesFor(needs: List<String>): Map<String, List<Pair<Long, Double>>> {
    val currencies = needs.filter { it.startsWith("FX;") }.map { it.split(';')[1] }.distinct()
    currencies.forEach { StockPriceStore.refreshFxSync(it) }
    return currencies.associateWith { StockPriceStore.fxRate(it)?.second.orEmpty() }
}
