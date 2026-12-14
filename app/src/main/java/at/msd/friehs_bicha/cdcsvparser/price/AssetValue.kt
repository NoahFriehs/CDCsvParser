package at.msd.friehs_bicha.cdcsvparser.price

import android.os.Looper
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.OfflinePriceNote
import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import java.io.File
import java.io.Serializable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The pinned price fallback hierarchy (pure, so the JVM tests can pin
 * the order without the executor / Looper / provider machinery):
 * fresh (5-minute TTL) -> stale (any age) -> static baseline -> 0.0.
 * A stored 0.0 (the endpoint's explicit "no value" answer) counts as
 * the stale entry and beats the static table: a symbol the provider
 * says is priceless keeps pricing at 0.0, not at an invented baseline.
 *
 * @param fresh a cache entry still inside the TTL, if any
 * @param stale the last stored entry of any age, if any (may be 0.0)
 * @param staticBaseline the static table's price (0.0 = unknown symbol)
 * @return the first available level of the hierarchy
 */
internal fun priceFallback(
    fresh: Double?,
    stale: Double?,
    staticBaseline: Double,
): Double = fresh ?: stale ?: staticBaseline

/**
 * Asset value class
 *
 * Price lookups that touch the network run on a shared daemon executor.
 * The volatile flags keep success/failure state consistent across threads.
 */
class AssetValue private constructor() : Serializable {
    internal val cache = PriceCache()

    /**
     * Where the last crypto prices survive the process (null before the app
     * context exists, e.g. in JVM tests): a cold start values the cards from
     * them at once, the first fetch refreshes them.
     */
    internal var cacheFile: File? = runCatching { File(App.instance.filesDir, CACHE_FILE_NAME) }.getOrNull()

    init {
        cacheFile?.takeIf { it.exists() }?.let { file ->
            runCatching { cache.restoreJson(file.readText()) }
                .onSuccess { FileLog.d("AssetValue", "Restored $it cached price(s) from the last session.") }
                .onFailure { FileLog.w("AssetValue", "Reading the price cache file failed: $it") }
        }
    }

    /**
     * Writes the cache to [cacheFile] (tmp + rename); a failure only costs the
     * next cold start. Synchronized: the bulk fetch and the worker refresh
     * share the one tmp file.
     */
    @Synchronized
    private fun persistCache() {
        val file = cacheFile ?: return
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(cache.toJson())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }.onFailure { FileLog.w("AssetValue", "Writing the price cache file failed: $it") }
    }

    /**
     * The newest known (possibly stale) price for [symbol] WITHOUT any
     * network access; null if the symbol is unknown to the cache.
     */
    fun cachedPrice(symbol: String): Double? = cache.getStale(symbol)?.let { withNoLiveStatic(symbol, it) }
            ?.takeIf { it.isFinite() && it > 0.0 }
    /**
     * Symbols the provider answered for without a price (no line for them):
     * known to have none, so the cards stop waiting for them - they stay
     * out of the cache (no manufactured 0.0) and in the no-price note.
     */
    val answeredWithoutPrice: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    @Volatile
    var isConnected = true
    @Volatile
    var isRunning: Boolean = true

    var priceProvider: BaseCryptoPrices = CryptoPricesCryptoCompare()

    /**
     * Memoized static baseline table (the C++ canon via the JNI binding):
     * the table is read-only for the process lifetime, so a per-symbol
     * memo is exact. 0.0 = unknown symbol.
     */
    private val staticPriceMemo = ConcurrentHashMap<String, Double>()

    /**
     * The static baseline lookup behind [staticPrice] (test seam: the
     * real one is the JNI binding into the C++ canon; the JVM tests
     * substitute a fake table, exactly like they do for [priceProvider]).
     */
    internal var staticLookup: (String) -> Double =
        { symbol -> CoreService.staticBaselinePrice(symbol) }

    /**
     * The static baseline EUR price for [symbol] from the C++ canon
     * (single source of the 144-symbol offline table); 0.0 when unknown.
     */
    private fun staticPrice(symbol: String): Double =
        staticPriceMemo.getOrPut(symbol) { staticLookup(symbol) }

    /** The static baseline EUR price (0.0 = none): the namesake guard's reference. */
    internal fun staticReferencePrice(symbol: String): Double = staticPrice(symbol)

    /**
     * [price] as the value to keep for [symbol]: a ticker without a live
     * price by design (a namesake collision) answers 0.0, which would beat
     * its static reference price - it keeps that price instead, 0.0 only
     * without one.
     */
    private fun withNoLiveStatic(symbol: String, price: Double): Double =
        if (price == 0.0 && CryptoPricesCryptoCompare.noLivePrice(symbol)) {
            staticPrice(symbol).takeIf { it > 0.0 } ?: 0.0
        } else {
            price
        }

    /**
     * The one funnel for a provider's bulk answer (the in-app pass, the
     * worker, the probe): caches what came back - a known-priceless symbol
     * as its explicit 0.0, see [withNoLiveStatic] - and persists, so every
     * path leaves the same cache for the next cold start.
     */
    private fun storeBulk(bulk: Map<String, Double>, epoch: Long): Boolean {
        if (wipedSince(epoch)) return false
        bulk.forEach { (symbol, price) -> cache.addPrice(symbol, withNoLiveStatic(symbol, price)) }
        persistCache()
        return true
    }

    /**
     * True when "delete all data" ran after [epoch] was read: the answer of
     * a fetch that started before belongs to the wiped state and is dropped
     * (storing it would write the deleted cache back).
     */
    private fun wipedSince(epoch: Long): Boolean =
        (WipeEpoch.current() != epoch).also { if (it) FileLog.i("AssetValue", "A wipe ran during the fetch; its prices are dropped.") }

    /**
     * The connectivity flag writer (result-based): a failed provider
     * fetch marks the app offline UNLESS the provider is in its 429
     * cooldown/blackout - a rate limit is not an outage, and the
     * existing cooldown semantics stay untouched either way. Successful
     * fetches reset the flag to true at their own call sites.
     */
    /** True while the provider's 429 cooldown is active (a rate limit, not an outage). */
    fun isRateLimited(): Boolean = priceProvider.isRateLimited()

    private fun markOfflineUnlessRateLimited() {
        if (priceProvider.isRateLimited()) {
            FileLog.e(
                "AssetValue",
                "Provider rate-limited (429 cooldown active); connectivity flag stays untouched."
            )
            return
        }
        isConnected = false
    }

    companion object {
        /** The persisted crypto price cache (deleted with the other price caches). */
        const val CACHE_FILE_NAME = "crypto_prices.json"

        @Volatile
        private var instance: AssetValue? = null

        /**
         * Shared single daemon thread for price checks (network calls).
         */
        private val executor: ExecutorService = Executors.newSingleThreadExecutor {
            Thread(it, "price-check").apply { isDaemon = true }
        }

        /**
         * Returns the running instance of AssetValue
         *
         * @return a instance of AssetValue
         */
        @JvmStatic
        fun getInstance(): AssetValue {
            // Double-checked locking; the instance is final after construction.
            return instance
                ?: synchronized(AssetValue::class.java) {
                    instance
                        ?: AssetValue().also { instance = it }
                }
        }

        /**
         * Drops the in-memory 5-minute price cache (and the static
         * baseline memo - harmless for the read-only table) for the
         * Settings "delete cache" feature. The on-disk JSON caches live
         * in the price package and are deleted by the caller.
         */
        @JvmStatic
        fun clearPriceCache() {
            val instance = getInstance()
            instance.cache.clear()
            instance.staticPriceMemo.clear()
        }
    }

    /**
     * Returns the price of the entered symbol
     *
     * @param symbol_ the symbol for which the price is needed
     * @return the price of the symbol or 0 if an error occurred
     */
    fun getPrice(symbol_: String): Double {
        if (symbol_ == "EUR") return 1.0 //euro is always 1, replace with api if needed

        cache.freshPrice(symbol_)?.let { return withNoLiveStatic(symbol_, it) }

        if (Looper.myLooper() == Looper.getMainLooper()) {
            // Row-building on the UI thread must never hit the network (a
            // cache-cold file with many symbols would be one API call per
            // row). The price comes from the bulk pass or later checks; in
            // the TTL gap between passes the stale value is shown instead
            // of 0.0 (a 0.0 price reads as a -100% position), and a never-
            // cached symbol degrades to its static baseline before the 0.0.
            val price = priceFallback(null, cache.getStale(symbol_)?.let { withNoLiveStatic(symbol_, it) }, staticPrice(symbol_))
            FileLog.d("AssetValue", "No fresh price for $symbol_ on the main thread; fallback chain yields $price.")
            return price
        }

        if (!isConnected) {
            FileLog.e("AssetValue", "No internet connection")
            isRunning = false
            // Offline: the same hierarchy as everywhere else (the fresh
            // check above already returned; stale of any age beats the
            // static baseline, which beats nothing).
            return priceFallback(null, cache.getStale(symbol_)?.let { withNoLiveStatic(symbol_, it) }, staticPrice(symbol_))
        }

        val epoch = WipeEpoch.current()
        when (val priceApi = priceProvider.getPrice(symbol_)) {
            null -> {
                isRunning = false
                markOfflineUnlessRateLimited()
                // Provider error: degrade through the hierarchy (stale
                // -> static -> 0.0) instead of a bare 0.0.
                return priceFallback(null, cache.getStale(symbol_)?.let { withNoLiveStatic(symbol_, it) }, staticPrice(symbol_))
            }

            0.0 -> {
                // does not exist at API-Endpoint - an authoritative "no
                // value" answer: store it (it then counts as a stale 0.0
                // entry and beats the static table), and the connection
                // flag comes back up (the endpoint answered).
                val kept = withNoLiveStatic(symbol_, priceApi)
                if (!wipedSince(epoch)) cache.addPrice(symbol_, kept)
                isConnected = true
                return kept
            }

            -1.0 -> {
                FileLog.e("AssetValue", "API error")
                isRunning = false
                markOfflineUnlessRateLimited()
                return priceFallback(null, cache.getStale(symbol_)?.let { withNoLiveStatic(symbol_, it) }, staticPrice(symbol_))
            }

            else -> {
                if (!wipedSince(epoch)) cache.addPrice(symbol_, priceApi)
                isConnected = true
                isRunning = true
                return priceApi
            }
        }
    }

    /**
     * @return true if the price cache still holds at least one entry within
     * the 5-minute TTL (i.e. per-row price lookups return fresh values)
     */
    fun hasFreshPrices(): Boolean = !cache.isStale()

    /** @return the price cache's value generation (see [PriceCache.generation]) */
    fun priceGeneration(): Long = cache.generation()

    /** @return the symbols currently in the price cache (may be stale) */
    fun cacheKeys(): List<String> = cache.keys()

    /**
     * Returns the newest known price of the given symbols WITHOUT any
     * network access (phase 1 of the parse price pass).
     *
     * "EUR" is pinned to 1.0. A symbol is priced with its fresh cache
     * entry or - in the TTL gap between refreshes - with its stale entry
     * (stale prices are shown by design, never a blank). A symbol with
     * no cache entry at all falls back to the static baseline; a 0.0
     * entry counts as known (the endpoint answered "no value for this
     * symbol") and beats the static table.
     *
     * @param symbols the symbols for which prices are needed
     * @return a map from symbol to price; a missing key = no known price
     * (no cache entry AND no usable static table entry)
     */
    fun getPricesFromCache(symbols: List<String>): Map<String, Double> {
        val prices = LinkedHashMap<String, Double>()
        for (symbol in symbols) {
            when {
                symbol == "EUR" -> prices[symbol] = 1.0
                // A fresh or a stale entry: the newest known price either way.
                // A 0.0 a namesake ticker cached before it kept its static price.
                else -> cache.getStale(symbol)?.let { prices[symbol] = withNoLiveStatic(symbol, it) }
                    ?: run {
                        // No cache entry at all: the static baseline.
                        // A table price of 0.0 is a curated "no
                        // trustworthy price" (like an unknown symbol)
                        // and stays missing.
                        val static = staticPrice(symbol)
                        if (static > 0.0) prices[symbol] = static
                    }
            }
        }
        return prices
    }

    /**
     * The offline valuation note for [symbols] (the held currencies):
     * null when the connection flag says online, or when no degraded
     * price is in use. A cache entry of ANY age counts as "in use" (that
     * is the point of the stale layer); a symbol with no cache entry at
     * all counts as static-filled when the baseline table knows it with
     * a > 0.0 price. Call it from the post-parse paths (the cpp-core
     * thread): the static memo's miss path is a BLOCKING hop to that
     * thread (the JNI rule), so an off-thread call would block the
     * caller for up to the 30-second hop timeout.
     */
    fun offlinePriceNote(symbols: List<String>): OfflinePriceNote? {
        if (isConnected) return null
        val held = symbols.filter { it != "EUR" }
        // Every held price fresh: the numbers are current, whatever the flag says.
        if (held.all { cache.testCache(it) }) return null
        val cacheUsed = held.filter { cache.getStale(it) != null }
        val staticUsed = held.filter { cache.getStale(it) == null && staticPrice(it) > 0.0 }
        if (cacheUsed.isEmpty() && staticUsed.isEmpty()) return null
        val oldestMs = cache.creationTimesFor(cacheUsed).minOrNull()
            ?.let { System.currentTimeMillis() - it.toEpochMilli() }
        return OfflinePriceNote(
            oldestAgeMinutes = oldestMs?.let { (it / 60_000L).toInt() },
            usesStaticBaseline = staticUsed.isNotEmpty(),
        )
    }

    /** One bulk fetch at a time; overlapping fires are no-ops. */
    @Volatile
    private var fetchInFlight = false

    /**
     * Fetches the prices of the symbols that have no FRESH cache entry
     * with one bulk provider call on the background executor, then
     * invokes [onCompleted] so the caller can re-post re-priced data.
     *
     * Stale entries are shown to the user by design during the TTL gap,
     * but they count as missing here so a re-run of the price pass
     * refreshes them. No-op WITHOUT [onCompleted] when there is nothing
     * to fetch (nothing changed - no re-post needed) or when a fetch is
     * already in flight (its completion re-posts).
     *
     * @param symbols the symbols to check ("EUR" is never fetched)
     * @param onCompleted invoked on the price-check thread AFTER the
     * fetch cached new prices, or after a failure that flipped
     * [isConnected] or [isRunning]. A failure that changes nothing skips it: the
     * re-post would fetch the same stale symbols again and loop.
     */
    fun fetchPricesBulkAsync(symbols: List<String>, onCompleted: () -> Unit) {
        val missing = symbols.filter { it != "EUR" && !cache.testCache(it) }.distinct()
        if (missing.isEmpty()) {
            // Everything is fresh: nothing changed, no re-post needed.
            return
        }
        // No early return while the flag says offline: this fetch is the
        // probe that brings it back (a flag set by a failed background pass
        // would otherwise stick while the cards show cached prices).
        if (fetchInFlight) {
            // Set before the executor call, so overlapping fires from the
            // parse pass and the stale-price refresh cannot double-fetch.
            return
        }
        fetchInFlight = true
        // Read before the fetch is queued: a wipe while it waits counts too.
        val epoch = WipeEpoch.current()
        executor.execute {
            val flagsBefore = isConnected to isRunning
            var cached = false
            try {
                val bulk = priceProvider.getPricesBulk(missing)
                if (bulk.isEmpty() && !probeAnswers(missing, epoch)) {
                    // Network failure: cache NOTHING. A failed fetch must
                    // not manufacture 0.0 prices that the re-post would
                    // turn into 0.00 card totals; the previous cache state
                    // stays the display fallback.
                    FileLog.e("AssetValue", "Bulk price fetch failed; keeping the previous cache state.")
                    isRunning = false
                    markOfflineUnlessRateLimited()
                } else if (bulk.isEmpty()) {
                    // The provider answers, it just has no price for these:
                    // not an outage (marking it one flipped the screen to
                    // "no internet" on every re-post).
                    FileLog.w("AssetValue", "No price for ${missing.size} symbol(s): ${missing.take(10)}")
                    answeredWithoutPrice.addAll(missing)
                    isConnected = true
                    isRunning = true
                } else {
                    // Cache only what came back. A symbol left out of a
                    // partial answer (rate limit, failed id search) keeps
                    // its stale / static fallback and is fetched again on
                    // the next pass; a known-priceless symbol arrives as
                    // an explicit 0.0.
                    cached = storeBulk(bulk, epoch)
                    isConnected = true
                    isRunning = true
                }
            } catch (e: Exception) {
                FileLog.e("AssetValue", "Bulk price fetch failed: $e")
                isRunning = false
                markOfflineUnlessRateLimited()
            } finally {
                fetchInFlight = false
            }
            if (cached || flagsBefore != (isConnected to isRunning)) onCompleted()
        }
    }

    /**
     * Whether the provider answers at all (a BTC probe), after a bulk call
     * for [asked] came back empty. Skipped during the rate-limit cooldown
     * and when BTC itself was asked (that answer already failed).
     */
    private fun probeAnswers(asked: List<String>, epoch: Long): Boolean {
        if (priceProvider.isRateLimited() || "BTC" in asked) return false
        val btc = priceProvider.getPricesBulk(listOf("BTC"))["BTC"] ?: return false
        if (btc > 0.0 && !wipedSince(epoch)) cache.addPrice("BTC", btc)
        return true
    }

    /**
     * Refreshes every cached symbol on the CALLING thread and reports
     * whether anything came back (the WorkManager price-refresh worker
     * must observe its own result).
     */
    fun reloadCacheSync(): Boolean = refreshSync(cache.keys())

    /**
     * The synchronous bulk refresh for [symbols] (the background worker
     * path — never call it on the main or cpp-core thread): fetches and
     * caches like the in-app bulk pass; false when nothing came back.
     */
    fun refreshSync(symbols: List<String>): Boolean {
        if (symbols.isEmpty()) return false
        // No early return on the offline flag: this call is the probe that
        // clears it (a flag left by an earlier failure would otherwise keep
        // every background pass of a warm process from fetching).
        val epoch = WipeEpoch.current()
        val bulk = priceProvider.getPricesBulk(symbols)
        if (bulk.isNotEmpty()) storeBulk(bulk, epoch)
        if (bulk.isEmpty()) markOfflineUnlessRateLimited() else isConnected = true
        isRunning = bulk.isNotEmpty()
        return bulk.isNotEmpty()
    }

    /**
     * Checks network connectivity by fetching a probe price on the
     * background executor.
     */
    fun check() {
        val epoch = WipeEpoch.current()
        executor.execute {
            when (val priceApi = priceProvider.getPricesBulk(listOf("BTC"))["BTC"]) {
                null -> {
                    FileLog.e("AssetValue", "API error")
                    isRunning = false
                    markOfflineUnlessRateLimited()
                }

                0.0 -> {
                    FileLog.e("AssetValue", "No price found for: BTC")
                    // The endpoint still answered successfully.
                    isConnected = true
                }

                else -> {
                    storeBulk(mapOf("BTC" to priceApi), epoch)
                    isConnected = true
                    isRunning = true
                }
            }
        }
    }

    internal fun shutdown() {
        executor.shutdown()
        executor.awaitTermination(1, TimeUnit.SECONDS)
    }
}
