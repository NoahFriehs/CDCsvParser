package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.coroutines.IO

/**
 * Historical EUR price series for the chart panels. Per symbol the
 * provider keeps the LAST KNOWN daily closes in the app-private
 * `history_prices.json`, so a re-parse (or a re-open of the screen)
 * re-values the buckets without any network.
 *
 * **Fetch chain (deep history):** when a window is wanted, the
 * [deepChain] (Bitstamp → Kraken → Binance → Crypto.com; the budget-limited
 * keyed CryptoCompare as the LAST deep source; then the keyless CoinGecko
 * 365-window as the catch-all) is asked for the missing days. Free keyless sources serve
 * the recent tail in one call each, so only symbols needing days older than
 * CC's 400-day horizon spend the CC monthly budget: the settled days are
 * cached forever, and [CcDeepLedger] keeps CC from re-buying a window it
 * already served (a late listing never fills the window start) for 30 days.
 *
 * Cache lifetime is incremental by design: every completed day's close is
 * FINAL, so a stale cache is never thrown away and refetched wholesale —
 * only the still-moving tail (fetched day .. today, or further back when
 * the wanted window is OLDER than the cache holds) is refetched and
 * merged, so relaunching the app never re-downloads weeks of settled data.
 *
 * The CoinGecko catch-all reuses the live-price path's shared 429
 * cooldown/blackout; a CoinGecko throttle no longer stops the whole pass
 * (the other chain sources keep working) and the next screen visit retries
 * only what is missing.
 */
class PriceHistoryProvider(
    private val prices: CryptoPricesCryptoCompare,
    private val deepChain: DeepHistoryChain = defaultDeepChain(),
    /** Where `history_prices.json` lives (the app's files dir). */
    private val cacheDir: () -> Path = { AppDirs.filesDir },
    /** The phase-1b / phase-3 intraday refinement. */
    private val newIntraday: () -> IntradayHistory = { IntradayHistory(prices) },
) {

    /** One symbol's daily prices; [fetchedDay] is the UTC day of the fetch. */
    class DailyPrices(val fetchedDay: Long, val points: List<Pair<Long, Double>>) {
        /** Oldest cached day (== fetch day for an empty series). */
        val firstDay: Long get() = points.firstOrNull()?.first ?: fetchedDay
    }

    private val cacheFile: Path by lazy {
        Path(cacheDir(), CACHE_FILE_NAME)
    }

    private var asked = 0
    private var landed = 0
    private var throttled = false

    /** The sources did not answer (offline, throttled): worth another pass soon. */
    val incomplete: Boolean get() = throttled || asked > 0 && landed == 0

    /** In-memory copy of the cache file, loaded on demand. */
    private val memo = HashMap<String, DailyPrices>()

    // This pass's series belong to the state it started in: after a "delete
    // all data" they must not be written back into the deleted cache file.
    private val startEpoch = WipeEpoch.current()
    private var cacheLoaded = false

    companion object {
        /** The longest a fetched series waits for its disk save. */
        const val SAVE_INTERVAL_MS = 5_000L
        private const val TAG = "PriceHistory"

        /** The daily-close cache in the app's files dir. */
        const val CACHE_FILE_NAME = "history_prices.json"
        private const val DAY_MS = 86_400_000L
        /**
         * A cached series is final only on the day it was fetched: its last
         * point is that hour's price of a still-open day (today's is pinned
         * to the LIVE prices by the chart code). From the next day on the
         * tail is fetched again, so the point becomes that day's close.
         */
        private const val CACHE_TTL_DAYS = 0L

        /**
         * The public (demo) CoinGecko API only keeps the last ~365 days of
         * market_chart data - a wider range fails with "Your request
         * exceeds the allowed time range" (verified empirically). Older
         * buckets are back-filled with the first known price by the chart
         * code instead.
         */
        /**
         * The keyless CoinGecko tier only keeps the last ~365 days of
         * market_chart data — the CATCH-ALL part of the chain is capped
         * there; the deep sources (Bitstamp/Kraken/CC) have no such cap.
         */
        private const val MAX_PUBLIC_HISTORY_DAYS = 365

        /**
         * True when the freshly fetched [fresh] series is consistent with the
         * already-settled [old] cache on the days both cover: fewer than 25%
         * of the overlap may deviate by more than a factor 2. Protects the
         * final daily closes from a deep source that served a SAME-NAMED
         * DIFFERENT COIN (or any unit/scale error) — a 22x price on settled
         * days is never a market move. With fewer than 30 overlapping days
         * there is nothing to contradict yet, and the check passes.
         */
        internal fun consistentWith(
            old: List<Pair<Long, Double>>,
            fresh: List<Pair<Long, Double>>,
        ): Boolean {
            val oldByDay = HashMap<Long, Double>(old.size)
            for ((day, price) in old) oldByDay[day] = price
            var overlap = 0
            var mismatch = 0
            for ((day, price) in fresh) {
                val cached = oldByDay[day] ?: continue
                if (cached <= 0.0 || price <= 0.0) continue
                overlap++
                val ratio = price / cached
                if (ratio > 2.0 || ratio < 0.5) mismatch++
            }
            return overlap < MIN_OVERLAP_DAYS || mismatch * 4 <= overlap
        }

        /** Below this many shared days no source can yet be proven wrong. */
        private const val MIN_OVERLAP_DAYS = 30

        /** Days without a close from which a series has a hole; shorter ones are halts and thin trading. */
        private const val HOLE_DAYS = 7

        /**
         * The last day before the first hole inside [points]; null = none.
         * Asked for again once a day: a source that was down then can fill
         * it, and for a coin nobody traded in between it stays.
         */
        internal fun holeStart(points: List<Pair<Long, Double>>): Long? =
            points.zipWithNext().firstOrNull { (a, b) -> b.first - a.first > HOLE_DAYS }?.first?.first

        /** Current UTC day (epoch days) - pass bookkeeping. */
        fun todayUtcDay(): Long = nowMs() / DAY_MS

        /**
         * Merges an old cached series with a freshly fetched tail (days
         * >= [cutDay]). From [cutDay] on the fetched [tail] wins (the
         * cached points there may be intraday snapshots of a still-open
         * day); days the tail is missing for — and everything before
         * [cutDay] — come from [old], because a completed day's close is
         * final and a gap must not erase settled data. Result: unique
         * days, ascending order.
         */
        fun merge(
            old: List<Pair<Long, Double>>,
            tail: List<Pair<Long, Double>>,
            cutDay: Long,
        ): List<Pair<Long, Double>> {
            val byDay = HashMap<Long, Double>()
            for ((day, price) in old) byDay[day] = price
            for ((day, price) in tail) if (day >= cutDay) byDay[day] = price
            return byDay.entries.sortedBy { it.key }.map { it.key to it.value }
        }
    }


    private fun loadCache() {
        if (cacheLoaded) return
        cacheLoaded = true
        try {
            SeriesCacheFile.read(cacheFile, "d").forEach { (symbol, entry) ->
                // A series saved before its ticker was blocklisted belongs
                // to a same-named different coin.
                if (CryptoPricesCryptoCompare.noLivePrice(symbol)) return@forEach
                memo[symbol] = DailyPrices(entry.stamp, entry.points)
            }
        } catch (e: Exception) {
            FileLog.w(TAG, "Failed to load the history cache: $e (refetching instead)")
        }
    }

    /** Set when [memo] holds entries the file does not have yet. */
    private var unsaved = false
    private var lastSaveMs = 0L

    /**
     * Saves at most every [SAVE_INTERVAL_MS]: the whole file is rewritten
     * each time, and once per symbol (163 growing rewrites a pass) kept
     * the garbage collector busy enough to stall the UI thread.
     * [flushCache] writes the rest when the loop ends or is cancelled.
     */
    private fun saveCacheSoon() {
        unsaved = true
        if (nowMs() - lastSaveMs >= SAVE_INTERVAL_MS) flushCache()
    }

    fun flushCache() {
        if (!unsaved) {
            // Nothing new to write: what a source sold was refused by the merge, asking again brings the same.
            deepChain.cacheSaved(WipeEpoch.current() == startEpoch)
            return
        }
        unsaved = false
        lastSaveMs = nowMs()
        deepChain.cacheSaved(saveCache())
    }

    /** True = the file holds [memo]. */
    private fun saveCache(): Boolean {
        if (WipeEpoch.current() != startEpoch) {
            FileLog.i(TAG, "A wipe ran during the pass; its cache is not saved.")
            return false
        }
        return try {
            SeriesCacheFile.write(cacheFile, "d", memo.mapValues { SeriesCacheFile.Entry(it.value.fetchedDay, it.value.points) })
            true
        } catch (e: Exception) {
            FileLog.w(TAG, "Failed to save the history cache: $e")
            false
        }
    }

    /**
     * Makes sure [symbols] have a usable cached history covering the last
     * [days] days. Two-phase: EVERY cached entry is published FIRST via
     * [onSymbol] (zero network), so a relaunch re-values the chart from
     * disk within milliseconds; only afterwards does the network phase
     * fetch/tail-refresh what is not fresh (fetched today),
     * publishing each symbol again as soon as it lands.
     *
     * A fresh entry only counts when it COVERS the wanted window: a cache
     * built for a smaller window (or a shorter export) is deep-backed in
     * phase 2 instead.
     *
     * @param intradaySymbols the symbol set of the phase-3 intraday
     *        REFINEMENT (the caller filters it to the positions the ledger
     *        still holds - zero symbols add no chart data); null = the full
     *        [symbols] set. The daily phase always covers [symbols] itself.
     * @param onProgress invoked with (done, total) after each symbol.
     * @param onSymbol invoked per entry as soon as it is available — the
     *        chart should re-value incrementally, never wait for the pass.
     * @return symbol -> history for everything available (a symbol is
     *         missing from the map only when it has no cache at all and
     *         every chain source declined it this pass).
     */
    suspend fun ensureAll(
        symbols: List<String>,
        days: Int,
        /** Today - the intraday frames' end day (refinement runs for every
         *  non-zero symbol, no activity gate); null = no intraday
         *  refinement this pass. */
        anchorDay: LocalDate?,
        intradaySymbols: List<String>? = null,
        onProgress: ((Int, Int) -> Unit)? = null,
        onSymbol: ((String, DailyPrices) -> Unit)? = null,
        onIntraday: ((String, IntradayHistory.IntradayData) -> Unit)? = null,
    ): Map<String, DailyPrices> = withContext(Dispatchers.IO) {
        loadCache()
        deepChain.beginPass()
        val range = days.coerceAtLeast(1)
        val today = todayUtcDay()
        val windowStart = today - range + 1
        val result = LinkedHashMap<String, DailyPrices>()
        var cgThrottleLogged = false
        var done = 0

        fun publish(symbol: String, entry: DailyPrices) {
            result[symbol] = entry
            onSymbol?.invoke(symbol, entry)
            done++
            onProgress?.invoke(done, symbols.size)
        }

        // Phase 1 (no network): every disk cache entry, published at once;
        // a fresh one that COVERS the wanted window is final.
        for (symbol in symbols) {
            val entry = memo[symbol]
            if (entry != null && (today - entry.fetchedDay) in 0..CACHE_TTL_DAYS &&
                entry.firstDay <= windowStart
            ) {
                publish(symbol, entry)
            } else if (entry != null && entry.points.isNotEmpty()) {
                // Old, or starting after the window: shown at once all the
                // same - phase 2 refines it, and only then does it count as done.
                onSymbol?.invoke(symbol, entry)
            }
        }

        // Phase 1b (no network): the disk-cached intraday refinement. The
        // network phases below take seconds per symbol; without this the
        // intraday frames showed only daily steps until phase 3 reached
        // each symbol, even with the sub-daily candles already on disk.
        val intraday = if (onIntraday != null && anchorDay != null) newIntraday() else null
        if (intraday != null) {
            for (symbol in intradaySymbols ?: symbols) {
                intraday.cached(symbol)?.let { onIntraday?.invoke(symbol, it) }
            }
        }

        // Phase 2 (network): every symbol not published above — stale
        // caches (tail refresh OR deep backfill when the wanted window is
        // older than the cache) and uncached symbols. The per-symbol
        // cancellation check makes a SUPERSEDED pass (a newer
        // request cancelled the job) stop after the symbol in flight —
        // without it, this fully blocking loop would run to completion
        // regardless of the cancellation.
        try {
            for (symbol in symbols) {
                if (result.containsKey(symbol)) continue
                coroutineContext.ensureActive()
                val entry = memo[symbol]
                // Refetch from here: the window start when the cache does not
                // reach it yet, else only the still-moving tail (fetched day ..
                // today). Settled days before that stay on disk, forever.
                val fromDay =
                    if (entry == null || entry.firstDay > windowStart) {
                        windowStart
                    } else {
                        // A delisted coin's past can end long before the day it was fetched, and
                        // a source that failed on one pass can have left a hole behind it.
                        minOf(entry.fetchedDay, entry.points.lastOrNull()?.first ?: entry.fetchedDay, holeStart(entry.points) ?: Long.MAX_VALUE)
                    }
                val refreshed = fetchAndMerge(symbol, entry, fromDay, today)
                asked++
                if (refreshed != null) landed++ else if (prices.isCoinGeckoInCooldown()) throttled = true
                if (refreshed != null) {
                    publish(symbol, refreshed)
                } else if (entry != null) {
                    // Every source failed: the stale cache beats nothing.
                    publish(symbol, entry)
                    if (!cgThrottleLogged && prices.isCoinGeckoInCooldown()) {
                        FileLog.i(TAG, "Deep chain empty for $symbol and CoinGecko throttled; keeping the stale cache (retry on the next visit).")
                        cgThrottleLogged = true
                    }
                } else {
                    FileLog.d(TAG, "No history for $symbol (every chain source declined it this pass).")
                    done++
                    onProgress?.invoke(done, symbols.size)
                }
            }
        } finally {
            flushCache()
        }
        // Phase 3: the intraday REFINEMENT for the 15-min / 6-hour chart
        // frames (15m/7 d + 6h/30 d candles ENDING AT TODAY, disk-cached per
        // symbol, at most one refetch per UTC day). Runs for every symbol in
        // [intradaySymbols] (the caller keeps the set to non-zero positions)
        // with NO activity gating - the price axis is independent of ledger
        // activity. Runs after the
        // daily phase so the sanity check sees the last daily close (today);
        // it never changes the daily result - a failure just leaves the
        // symbol to the flatten fallback (daily close held flat + live
        // pin). NOTE: no "History for ..." log line here (the per-symbol
        // pass test counts those) - the intraday fetch logs its own
        // "Intraday for ..." line.
        if (intraday != null && anchorDay != null) {
            try {
                for (symbol in intradaySymbols ?: symbols) {
                    coroutineContext.ensureActive()
                    intraday.ensure(symbol, result[symbol]?.points.orEmpty(), anchorDay)
                        ?.let { onIntraday?.invoke(symbol, it) }
                }
            } finally {
                intraday.flushCache()
            }
        }
        onProgress?.invoke(done, symbols.size)
        result
    }

    /**
     * Fetches [fromDay]..[today] for [symbol] through the deep chain
     * (Bitstamp → Kraken → Binance → Crypto.com → keyed CC) with the keyless CoinGecko
     * 365-window as the catch-all below, and merges the result over
     * [entry]'s cached past.
     *
     * @return the merged entry, or null when every source declined (the old
     *         entry then stays in place instead of being discarded).
     */
    private fun fetchAndMerge(
        symbol: String,
        entry: DailyPrices?,
        fromDay: Long,
        today: Long,
    ): DailyPrices? {
        val merged = deepChain.fetch(symbol, fromDay, today)?.let { (series, sourceName) ->
            when {
                entry != null && !consistentWith(entry.points, series) -> {
                    FileLog.w(TAG, "Deep history from $sourceName for $symbol contradicts the already-settled cached days (mismatched overlap); rejecting it, keeping the old cache.")
                    null
                }

                else -> DailyPrices(today, merge(entry?.points ?: emptyList(), series, fromDay))
                    .also {
                        // One line per fetched symbol (deep or tail): the
                        // history-pass test counts these to prove no
                        // symbol is fetched twice for one request. A past
                        // that ends before today is logged with its tail.
                        if (it.points.last().first >= today - 1) {
                            FileLog.i(TAG, "History for $symbol: ${it.points.size} days (via $sourceName).")
                        } else {
                            FileLog.d(TAG, "Deep past for $symbol from $sourceName ends ${it.points.last().first}; adding the tail.")
                        }
                    }
            }
        }
        if (merged != null) {
            memo[symbol] = merged
            saveCacheSoon()
            // A delisted coin's deep past ends before today: the tail below
            // still adds its present.
            if (merged.points.last().first >= today - 1) return merged
        }
        val base = merged ?: entry
        // Catch-all: the keyless CoinGecko window (365 days) covers the TAIL
        // even when a deep source has no pair for the symbol.
        if (prices.isCoinGeckoInCooldown()) return merged
        val cgDays = (today - fromDay + 1).toInt().coerceIn(1, MAX_PUBLIC_HISTORY_DAYS)
        val cgFrom = today - cgDays + 1L
        val tail = prices.getHistory(symbol, cgDays)
        if (tail == null || tail.isEmpty()) {
            FileLog.d(TAG, "Tail fetch failed for $symbol (fromDay=$fromDay); keeping the ${if (base == null) "" else "${today - base.fetchedDay}-day-old "}cache.")
            return merged
        }
        if (base != null && !consistentWith(base.points, tail)) {
            FileLog.w(TAG, "The CoinGecko tail for $symbol contradicts the settled days; rejecting it.")
            return merged
        }
        val result = DailyPrices(today, merge(base?.points ?: emptyList(), tail, maxOf(cgFrom, fromDay)))
        memo[symbol] = result
        saveCacheSoon()
        FileLog.i(TAG, "History for $symbol: ${result.points.size} days (via CoinGecko tail).")
        return result
    }
}

/**
 * Free keyless sources first; the budget-limited keyed CryptoCompare last.
 * Runtime user key (Settings) > build-time key > keyless: the provider is
 * re-created on every screen visit, so a changed key applies on the next.
 */
private fun defaultDeepChain(): DeepHistoryChain {
    val binance = BinanceHistorySource(
        usdRates = {
            StockPriceStore.refreshFxSync("USD")
            FiatCash.dailyEur("USD").orEmpty()
        },
    )
    return DeepHistoryChain(
        listOf(
            BitstampHistorySource(),
            KrakenHistorySource(),
            binance,
            CryptoComHistorySource(eurPerUsd = binance::eurPerUsd),
            CryptoCompareHistorySource(apiKey = PriceApiKey.cryptoCompareKey()),
        ),
    )
}
