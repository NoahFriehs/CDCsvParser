package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch

private const val TAG = "CoreService"

/** The securities still held (a position sold to 0 needs no quote); joins the cpp-core thread. */
fun CoreService.Companion.openSecurities(): List<String> =
    runCatching { query("OPEN") }
        .onFailure { FileLog.w(TAG, "OPEN query failed, no securities refreshed: $it") }
        .getOrDefault(emptyList()).filter(Securities::isIsin)

/**
 * The held symbols a price alert may target: the core's
 * currency list minus the internal "EUR" cash buffer (an alert
 * on the cash buffer is meaningless - its price is pinned to
 * 1.0). Runs on the cpp-core thread; empty when the core is
 * not live.
 */
fun CoreService.Companion.heldAlertSymbols(): List<String> = onCoreThread {
    if (!isRunning) return@onCoreThread emptyList()
    // Held now (the list has every coin that ever had a row), and one the core's alert line takes.
    val open = codec.query("OPEN").orEmpty().toSet()
    instance.heldCurrencies().filter { it != "EUR" && it in open && it.all(Char::isLetterOrDigit) }
}

/**
 * The held symbols for a background price pass. With no model in
 * this process (the app was closed: the worker started it), the
 * core is loaded from its save files first — only when the user
 * opted into an on-device model ("Store data local"). Empty when
 * nothing is or can be loaded. Runs on the cpp-core thread.
 */
fun CoreService.Companion.symbolsForBackgroundPass(): List<String> = onCoreThread {
    if (!isRunning) {
        if (!isCoreInitialized || !StartupPrefs.isDataLocal) {
            return@onCoreThread emptyList()
        }
        if (!instance.loadFromSaveForBackground()) return@onCoreThread emptyList()
    }
    instance.heldCurrencies().filter { it != "EUR" }
}

/** True when the live model holds something a price pass must price first. */
fun CoreService.Companion.holdsPriced(): Boolean = symbolsForBackgroundPass().isNotEmpty() || openSecurities().isNotEmpty()

/**
 * Pushes one store's cached quotes into the core (the cpp-core
 * thread). Only a live model takes prices: a background pass may
 * run with the library loaded and no model.
 */
internal fun CoreService.Companion.pushQuotes(store: QuoteStore) {
    onCoreThread {
        if (isRunning) store.pushToCore(instance)
    }
}

/**
 * The stock price pass: refreshes the holdings' quotes (blocking
 * network - call off the main and cpp-core threads) and pushes the
 * cached prices into the core. Returns true when a price changed.
 */
fun CoreService.Companion.refreshStockPricesSync(): Boolean = QuoteStores.refreshAll(listOf(StockQuotes))

private val stockPassRunning = atomic(false)
private val stockScope = coreScope(Dispatchers.IO) { e ->
    FileLog.e(TAG, "Stock price pass failed: ${e::class.qualifiedName}: ${e.message}")
}

/** Runs [refreshStockPricesSync] in the background, at most one at a time. */
fun CoreService.Companion.launchStockPricePass() {
    if (!stockPassRunning.compareAndSet(false, true)) return
    stockScope.launch {
        try {
            refreshStockPricesSync()
            repostIfQuotesMoved()
        } finally {
            stockPassRunning.value = false
        }
    }
}

/** Re-posts when the stock quotes or rates moved since the last post: the cards read them only there. */
internal fun CoreService.Companion.repostIfQuotesMoved() {
    if (!quotesMoved()) return
    submitToCore {
        if (!isRunning || !quotesMoved()) return@submitToCore
        FileLog.d(TAG, "Stock quotes moved since the last post; re-posting.")
        instance.provideDataToActivityFromCppCore()
        StockPriceStore.publish()
    }
}

private fun CoreService.Companion.quotesMoved(): Boolean =
    postedQuotesGeneration >= 0 && StockPriceStore.contentGeneration != postedQuotesGeneration

/**
 * Re-runs the core price pass (re-price + re-post) on a screen
 * resume when the shown figures are outdated: the cache is past
 * its 5-minute TTL (the pass fetches fresh values), or it already
 * holds newer values than the last post (the background worker
 * refreshes the cache but never posts — without this the
 * core-pinned figures would wait for a re-parse or restart).
 * The provider-side cooldowns make the fetch a fast-fail, not a storm.
 */
fun CoreService.Companion.refreshPricesIfStale() {
    val assetValues = AssetValue.getInstance()
    val repost = PriceRepost.shouldRepost(
        coreLive = isRunning,
        hasFreshPrices = assetValues.hasFreshPrices(),
        cacheGeneration = assetValues.priceGeneration(),
        postedGeneration = postedPriceGeneration,
        quotesGeneration = StockPriceStore.contentGeneration,
        postedQuotesGeneration = postedQuotesGeneration,
    )
    // The stock quotes have their own TTL inside the store.
    launchStockPricePass()
    if (!repost) return
    FileLog.d(TAG, "Shown prices outdated; re-running the price pass.")
    submitToCore { instance.provideDataToActivityFromCppCore() }
}

/**
 * The core's alert pass (the latched crossing state machine,
 * core-owned): pushes this process's current cache prices into
 * the core (the same order contract as the in-app price pass),
 * then lets the core evaluate the sheet's price alerts (the
 * core's current prices - the same hierarchy the valuation
 * uses) and the goal-achieved state against the goal progress.
 * Returns the FIRED lines the core built (`FIRED;PRICE;...` /
 * `FIRED;GOAL;...`) for
 * [at.msd.friehs_bicha.cdcsvparser.alerting.Notifier] to
 * deliver; the state, the thresholds and the math never cross
 * the ABI.
 *
 * Call it ONLY after a price pass that produced fresh values:
 * a no-op pass (e.g. a 429 blackout tick) must not call it -
 * the alerts then wait for the next real pass (documented).
 * Empty when the core is not live or nothing fired. Runs on the
 * cpp-core thread.
 */
fun CoreService.Companion.alertPass(): List<String> = onCoreThread {
    if (!isRunning) return@onCoreThread emptyList()
    // Budgets and raises need no price: a bank or card model holds nothing.
    QuoteStores.pushAll(instance)
    codec.alertCheck() ?: emptyList()
}
