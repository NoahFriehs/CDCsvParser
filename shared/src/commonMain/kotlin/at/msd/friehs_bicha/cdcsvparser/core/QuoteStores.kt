package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.core.CoreService.Companion.priceProvider
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities

/**
 * One store of current quotes. The background pass, every core post and
 * the wipes walk [QuoteStores.all] instead of naming each store; each store
 * keeps its own TTL, cooldown and persistence.
 */
interface QuoteStore {
    val name: String

    /** The symbols a background pass refreshes (may load the stored model); blocking. */
    fun passSymbols(): List<String>

    /** Refreshes [symbols] past this store's TTL; blocking network. True = new values. */
    fun refreshSync(symbols: List<String>): Boolean

    /**
     * Pushes the cached quotes (any age) into the core and returns them.
     * Runs on the cpp-core thread.
     */
    fun pushToCore(core: CoreService): Map<String, Double>

    /** Tells observers that new values are in the core (after the push). */
    fun publish()

    /** Drops every cached quote (the settings cache delete and the full wipe). */
    fun clear()

    /** Drops what is in memory and takes the stored quotes (the cache file was replaced). */
    fun reread()
}

/** Crypto: the process [AssetValue] cache (5-minute TTL, re-fetched per process). */
internal object CryptoQuotes : QuoteStore {
    override val name = "crypto"

    override fun passSymbols(): List<String> =
        QuoteStores.backgroundSymbols(priceProvider.cacheKeys()) { CoreService.symbolsForBackgroundPass() }

    override fun refreshSync(symbols: List<String>): Boolean =
        priceProvider.refreshSync(FiatCash.coinsOf(symbols))

    override fun pushToCore(core: CoreService): Map<String, Double> = pushHeld(core)

    /**
     * The held wallets' prices into the core: coins from the crypto cache,
     * securities (ISIN wallets) from the stock quotes.
     */
    fun pushHeld(core: CoreService): Map<String, Double> {
        val held = core.heldCurrencies()
        val prices = HeldPrices.fromCache(held)
        core.pushPricesToCore(held, prices)
        return prices
    }

    // Screens notice new crypto values through the cache generation.
    override fun publish() = Unit

    override fun clear() = AssetValue.clearPriceCache()
    override fun reread() = AssetValue.rereadPriceCache()
}

/** Stocks and ETFs: [StockPriceStore] (15-minute TTL, persisted JSON). */
internal object StockQuotes : QuoteStore {
    override val name = "stocks"

    // The open securities wallets (ISINs).
    override fun passSymbols(): List<String> = CoreService.openSecurities()

    override fun refreshSync(symbols: List<String>): Boolean = StockPriceStore.refreshSync(symbols)

    // ISIN wallets are valued with the crypto price push (HeldPrices reads
    // the stock quotes for them). Only the held prices come back: the store
    // also holds benchmark / watchlist tickers, and one named like a held
    // coin would mark that coin priced.
    override fun pushToCore(core: CoreService): Map<String, Double> = CryptoQuotes.pushHeld(core)

    override fun publish() = StockPriceStore.publish()

    override fun clear() = StockPriceStore.clear()
    override fun reread() = StockPriceStore.reread()
}

object QuoteStores {
    private const val TAG = "QuoteStores"

    /** Crypto first: its symbol lookup is what loads a stored model in a cold process. */
    val all: List<QuoteStore> = listOf(CryptoQuotes, StockQuotes)

    /**
     * The background pass over every store: refresh, push into the core,
     * publish. Blocking network - call off the main and cpp-core threads.
     * Returns true when any store got new values; a failing store is
     * logged and does not stop the others.
     */
    fun refreshAll(stores: List<QuoteStore> = all, push: (QuoteStore) -> Unit = ::pushOne): Boolean {
        var changed = false
        for (store in stores) {
            val symbols = runCatching { store.passSymbols() }
                .onFailure { FileLog.e(TAG, "${store.name}: symbol lookup failed: $it") }
                .getOrDefault(emptyList())
            if (symbols.isEmpty()) continue
            val storeChanged = runCatching { store.refreshSync(symbols) }
                .onFailure { FileLog.e(TAG, "${store.name}: price pass failed: $it") }
                .getOrDefault(false)
            FileLog.d(TAG, "${store.name}: ${symbols.size} symbol(s), changed=$storeChanged")
            if (!storeChanged) continue
            push(store)
            // After the push: a screen re-reading on the bump sees the new value.
            store.publish()
            changed = true
        }
        return changed
    }

    /** Pushes every store into [core]; the held positions' merged quotes. Runs on the cpp-core thread. */
    fun pushAll(core: CoreService): Map<String, Double> =
        all.fold(emptyMap()) { acc, store -> acc + store.pushToCore(core) }

    /** Drops every store's cached quotes. */
    fun clearAll() = all.forEach { it.clear() }

    fun rereadAll() = all.forEach { it.reread() }

    /**
     * The crypto symbols a background pass refreshes (pure, JVM-tested): the
     * core's held symbols ([fromCore] loads the stored model in a cold
     * process - the alert pass needs it live), else the cached symbols. The
     * persisted price cache is filled in every process, so it cannot tell a
     * cold process from a warm one.
     */
    fun backgroundSymbols(cached: List<String>, fromCore: () -> List<String>): List<String> =
        fromCore().ifEmpty { cached }

    private fun pushOne(store: QuoteStore) {
        CoreService.pushQuotes(store)
    }
}
