package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind
import at.msd.friehs_bicha.cdcsvparser.app.WatchItemLine
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Coins and securities by name, for the user to pick from: a bare ticker can be both. */
object InstrumentSearch {

    private const val MAX_PER_KIND = 5
    private val SECURITY_TYPES = setOf("ETF", "EQUITY", "MUTUALFUND", "INDEX")

    internal var searchCoins: (String) -> List<PriceApi.CoinGeckoSearchCoin>? = {
        // The app's own price source: its rate-limit pause holds for the search too.
        (AssetValue.getInstance().priceProvider as? CryptoPricesCryptoCompare)?.searchCoins(it)
    }
    internal var searchSecurities: (String) -> List<Instrument>? = StockPriceStore::search

    /** What [query] can mean, coins first; empty = nothing found or no answer. Blocking network. */
    fun find(query: String): List<Instrument> =
        coins(searchCoins(query).orEmpty()) + searchSecurities(query).orEmpty().take(MAX_PER_KIND)

    /**
     * One coin per ticker: the one the price sources value under it. Another
     * coin of the same letters is left out, or a pick would show the price
     * of a coin the user did not choose.
     */
    internal fun coins(found: List<PriceApi.CoinGeckoSearchCoin>): List<Instrument> = found
        .groupBy { it.symbol.uppercase() }
        .mapNotNull { (symbol, sameTicker) ->
            if (!WatchItemLine.isValidSymbol(symbol) || CryptoPricesCryptoCompare.noLivePrice(symbol)) return@mapNotNull null
            val curated = CuratedCoinIds.of(symbol)
            val coin = if (curated == null) sameTicker.first() else sameTicker.firstOrNull { it.id == curated }
            coin?.let { Instrument(symbol, InstrumentKind.COIN, it.name) }
        }
        .take(MAX_PER_KIND)

    /** The hits of a Yahoo search reply that have prices in the app. */
    internal fun securities(json: JsonElement): List<Instrument> =
        runCatching { json.jsonObject["quotes"]!!.jsonArray }.getOrNull().orEmpty().mapNotNull { quote ->
            val o = quote as? JsonObject ?: return@mapNotNull null
            fun text(key: String) = runCatching { o[key]?.jsonPrimitive?.contentOrNull }.getOrNull()?.ifEmpty { null }
            val symbol = text("symbol")?.takeIf(WatchItemLine::isValidSymbol) ?: return@mapNotNull null
            if (text("quoteType") !in SECURITY_TYPES) return@mapNotNull null
            Instrument(symbol, InstrumentKind.STOCK, text("longname") ?: text("shortname").orEmpty(), text("exchDisp").orEmpty())
        }
}
