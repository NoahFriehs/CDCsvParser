package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import kotlin.math.abs
import at.msd.friehs_bicha.cdcsvparser.core.repostIfQuotesMoved
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider.DailyPrices
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlin.concurrent.Volatile
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.coroutines.IO

/**
 * The single process-wide price-history pass. Screen visits are
 * OBSERVERS: [ensureAll] with the current export's currencies either
 * attaches to a pass that already covers the request (live, or completed
 * earlier today — every entry is fresh then) or supersedes the current
 * pass and starts a new one. The pass runs in the process scope, so it
 * survives screen navigation — a return re-joins the SAME live counters
 * instead of starting a second run.
 *
 * Why not view-scoped: the provider pass is fully blocking (its sources
 * answer without suspending), so a view-scope cancellation on navigation
 * was never observed — the old pass kept running while the returning visit
 * started a second one, and both wrote into the screen's Compose state:
 * the jumping "80 of xx / 7 of xx" counter and the duplicate fetches.
 *
 * [history] / [progress] live here on purpose: every visit passes the same
 * Compose state objects to the screens, so mid-pass values are live.
 */
object PriceHistoryPass {
    private const val TAG = "PriceHistoryPass"

    /** The days the widget reads: its spark line and the 30-day change. */
    internal const val CLOSES_DAYS = 32

    /** The internal cash buffer (fiat - face value, never fetched). */
    private const val FIAT_SYMBOL = "EUR"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Per-symbol history published so far (grows in; shared with screens). */
    val history: MutableState<Map<String, DailyPrices>> = mutableStateOf(emptyMap())

    /**
     * Per-symbol intraday refinement published by the pass's
     * phase 3; the intraday chart frames flatten it (missing entry = the
     * symbol only has the daily-held-flat fallback).
     */
    val intraday: MutableState<Map<String, IntradayHistory.IntradayData>> = mutableStateOf(emptyMap())

    /** (done, total) of the current pass; null = no pass started yet. */
    val progress: MutableState<Pair<Int, Int>?> = mutableStateOf(null)

    /** True while a pass fetches: a symbol missing now may still arrive. */
    val running: MutableState<Boolean> = mutableStateOf(false)

    private var job: Job? = null
    private var passSymbols: List<String> = emptyList()
    private var passIntradaySymbols: List<String>? = null
    private var passDays: Int = 0
    private var passAnchorDay: Long = Long.MIN_VALUE
    // Written by the pass's job, read by the next ensureAll on the caller's thread.
    @Volatile
    private var passCompletedDay: Long = -1L
    /** Wall clock of the last completed pass: the intraday frames need
     *  candles up to now, so a pass serves them only this long. */
    @Volatile
    private var passCompletedAtMs: Long = 0L
    private const val INTRADAY_MAX_AGE_MS = 30 * 60_000L

    /** When a pass whose sources did not answer may run again; 0 = the last one was complete. */
    @Volatile
    private var retryAtMs: Long = 0L
    private const val RETRY_AFTER_MS = 5 * 60_000L
    private fun retryDue() = retryAtMs != 0L && nowMs() >= retryAtMs

    /**
     * Symbols reach [history] / [intraday] in batches at most this often:
     * every publish re-runs the screens' series math on the main thread,
     * so one publish per symbol (a cache burst = dozens within a second)
     * made the app stutter while prices loaded.
     */
    private const val PUBLISH_INTERVAL_MS = 400L
    private val lock = SynchronizedObject()
    private val pendingHistory = HashMap<String, DailyPrices>()
    private val pendingIntraday = HashMap<String, IntradayHistory.IntradayData>()
    /** The provider reports progress per symbol: it rides the same batches. */
    private var pendingProgress: Pair<Int, Int>? = null
    private var flushScheduled = false

    /**
     * Makes sure [symbols] have EUR price history covering the last [days]
     * days, either by attaching to the current pass (see the class
     * doc) or by superseding it and starting a new one, which then
     * publishes progress into [history] / [progress] in the background.
     * [anchorDay] (today - the frames' end day) anchors the intraday
     * refinement (it runs for ALL non-zero symbols, no activity gate);
     * a pass anchored elsewhere does not cover the request.
     * [intradaySymbols] (default = [symbols]) is the refinement's symbol
     * set: the caller filters it to the positions the ledger still holds -
     * zero symbols contribute nothing to any frame; the daily phase
     * always covers [symbols].
     *
     * The internal EUR cash buffer may sit in [symbols] (the per-wallet
     * series is buffer-inclusive) but is FIAT-SKIPPED: it is never
     * fetched or refined (its price is 1.0 by definition) and instead
     * gets a synthetic face-value daily series published into
     * [history], so a buffer-scoped consumer can price every day.
     */
    /**
     * Adds [symbol] (the chart's benchmark, not held) to the current
     * request, so the one pass - and its one cache writer - fetches it too;
     * a pass that already covers it over [days] attaches; a shorter one is
     * re-run over the longer range. With no request yet it runs alone.
     */
    fun ensureAlso(symbol: String, days: Int): Unit = synchronized(passLock) {
        joined.add(symbol)
        if (symbol in passSymbols && days <= passDays && (job?.isActive == true || !retryDue())) return
        if (passSymbols.isEmpty()) {
            ensureAll(listOf(symbol), days, null, intradaySymbols = emptyList())
            return
        }
        val anchor = if (passAnchorDay == Long.MIN_VALUE) null else LocalDate.fromEpochDays(passAnchorDay)
        // With its intraday prices: the comparison is drawn in the short ranges too.
        ensureAll(
            (passSymbols + symbol).distinct(),
            maxOf(passDays, days),
            anchor,
            intradaySymbols = ((passIntradaySymbols ?: passSymbols) + symbol).distinct(),
        )
    }

    /**
     * Re-runs the current pass when an intraday frame is shown and the
     * last pass is older than [INTRADAY_MAX_AGE_MS]: its candles stop
     * where that pass ended. The daily phases answer from their caches.
     */
    fun refreshIntradayIfStale() {
        if (passSymbols.isEmpty() || passAnchorDay == Long.MIN_VALUE) return
        ensureAll(passSymbols, passDays, LocalDate.now(), passIntradaySymbols)
    }

    fun ensureAll(
        symbols: List<String>,
        days: Int,
        anchorDay: LocalDate?,
        intradaySymbols: List<String>? = null,
    ): Unit = synchronized(passLock) {
        // A joined symbol (a benchmark, a moved coin) stays in the export's request.
        val joinedNow = joined.filter { it in passSymbols && it !in symbols }
        startPass(symbols + joinedNow, days, anchorDay, intradaySymbols ?: symbols.takeIf { joinedNow.isNotEmpty() })
    }

    /**
     * What the background pass asks for so that the [held] coins' last closes
     * are of [today]: the symbols and the days; null = the pass has them.
     */
    internal fun closesRequest(
        held: List<String>,
        passSymbols: List<String>,
        passDays: Int,
        completedDay: Long,
        today: Long,
        /** That pass got no answer for some of them, and may ask again. */
        retryDue: Boolean = false,
    ): Pair<List<String>, Int>? {
        if (held.isEmpty() || !retryDue && completedDay >= today && passDays >= CLOSES_DAYS && passSymbols.containsAll(held)) return null
        return (passSymbols + held).distinct() to maxOf(passDays, CLOSES_DAYS)
    }

    /**
     * Brings the daily closes of what [walletSeries] still holds up to today
     * and waits for them, with the app closed too. It joins the app's own
     * request: one pass, one writer of the cache file.
     */
    suspend fun refreshCloses(walletSeries: List<String>) {
        val held = parseWalletSeries(walletSeries).filterValues { abs(it.last().balance) > 1e-9 }.keys.filter { it != FIAT_SYMBOL }
        val running = synchronized(passLock) {
            closesRequest(held, passSymbols, passDays, passCompletedDay, PriceHistoryProvider.todayUtcDay(), retryDue())
                ?.let { (symbols, days) -> ensureAll(symbols, days, null, passIntradaySymbols ?: emptyList()) }
            // Also one somebody else started: its closes are what the caller waits for.
            job
        }
        running?.join()
    }

    /** Requests come from the main thread and from the lists' background work. */
    private val passLock = SynchronizedObject()

    /** The symbols [ensureAlso] added to the pass. */
    private val joined = HashSet<String>()

    /** Rises with each pass: a superseded one's symbol in flight must not write the counter of the next. */
    @Volatile
    private var passNumber = 0

    private fun startPass(symbols: List<String>, days: Int, anchorDay: LocalDate?, intradaySymbols: List<String>?) {
        if (symbols.isEmpty()) return
        // The fiat-skip split (see the doc): the request's currency set
        // stays authoritative (covers / pass identity run on the FULL
        // set - a buffer-inclusive and a crypto-only request for the
        // same export attach to each other), only the fetch and the
        // refinement drop the fiat side.
        // Securities (ISIN wallets) come from the stock quotes' daily closes.
        val (face, fiatFx, securities, fetchSymbols) = sources(symbols)
        val live = job?.isActive == true
        val covers = passSymbols.toHashSet().containsAll(symbols) &&
            passDays >= days &&
            (anchorDay == null || passAnchorDay == anchorDay.toEpochDays())
        val intradayCurrent = anchorDay == null ||
            nowMs() - passCompletedAtMs < INTRADAY_MAX_AGE_MS
        if (covers && (live || (passCompletedDay >= PriceHistoryProvider.todayUtcDay() && intradayCurrent && !retryDue()))) {
            FileLog.d(
                TAG,
                "Attaching to the ${if (live) "live" else "completed"} history pass " +
                    "(${symbols.size} symbols, ${days} d).",
            )
            return
        }
        if (live) {
            FileLog.i(
                TAG,
                "Superseding the live history pass (${passSymbols.size} symbols, ${passDays} d) " +
                    "with a new request (${symbols.size} symbols, ${days} d).",
            )
            // A superseded pass stops after the symbol in flight; the new one
            // waits for its last save.
            job?.cancel()
        }
        if (!symbols.toHashSet().containsAll(passSymbols)) {
            // Different export: the old maps no longer describe this one.
            // (One symbol more - a benchmark - keeps them: they are per symbol.)
            // (The reset also drops a previously published face series -
            // it is re-published below with the new window.)
            resetPublished()
        }
        passSymbols = symbols
        passIntradaySymbols = intradaySymbols
        passDays = days
        passAnchorDay = anchorDay?.toEpochDays() ?: Long.MIN_VALUE
        publishFaceSeries(face, days)
        publishFiatFx(fiatFx)
        publishSecurities(securities)
        if (fetchSymbols.isEmpty()) {
            running.value = false
            // A fiat-only request never touches the chain.
            passCompletedDay = PriceHistoryProvider.todayUtcDay()
            passCompletedAtMs = nowMs()
            setProgressNow(symbols.size to symbols.size)
            return
        }
        val prices = AssetValue.getInstance().priceProvider as? CryptoPricesCryptoCompare
        if (prices == null) {
            running.value = false
            FileLog.w(TAG, "Live price provider is not CryptoPricesCryptoCompare; no history pass.")
            return
        }
        setProgressNow(0 to symbols.size)
        running.value = true
        val superseded = job
        val number = ++passNumber
        job = scope.launch {
            var incomplete = false
            try {
                // Its cache file must be written before this pass reads it: a
                // series bought from the limited source is not sold twice.
                superseded?.join()
                val provider = PriceHistoryProvider(prices)
                provider.ensureAll(
                    symbols = fetchSymbols,
                    days = days,
                    anchorDay = anchorDay,
                    // Coins only: a security's ISIN would go to the coin search.
                    intradaySymbols = (intradaySymbols ?: fetchSymbols).filter(fetchSymbols.toHashSet()::contains),
                    onProgress = { done, total -> if (number == passNumber) addProgress(done to total) },
                    onSymbol = { symbol, entry -> addSymbol(symbol, entry) },
                    onIntraday = { symbol, entry -> addIntraday(symbol, entry) },
                )
                incomplete = provider.incomplete
            } catch (e: CancellationException) {
                // Superseded by a newer request: the replacement owns the
                // counters now.
                return@launch
            } catch (e: Exception) {
                // A failed pass publishes nothing more: say so, or the
                // waiting screens would wait for good.
                FileLog.e(TAG, "History pass failed: $e")
                flush()
                running.value = false
                return@launch
            }
            passCompletedDay = PriceHistoryProvider.todayUtcDay()
            passCompletedAtMs = nowMs()
            retryAtMs = if (incomplete) nowMs() + RETRY_AFTER_MS else 0L
            // The settled state must hold every symbol when running drops.
            flush()
            setProgressNow(symbols.size to symbols.size)
            running.value = false
            FileLog.i(
                TAG,
                "History pass complete: ${history.value.size}/${symbols.size} symbols priced " +
                    "(range ${days} d).",
            )
            // No fresh live price (a rate-limited source): the held coins were
            // valued without the closes that just arrived - value them again.
            if (!AssetValue.getInstance().hasFreshPrices()) {
                runCatching { CoreService.repost() }
                    .onFailure { FileLog.w(TAG, "Re-valuing after the history pass failed: $it") }
            }
        }
    }

    /**
     * The fiat side's published state: one 1.0 close per day of the
     * requested window (ascending). Completes synchronously (no
     * network); a consumer pricing a day BEFORE the series starts
     * back-fills to the first close - 1.0 likewise - so the window
     * only needs to cover the requested range, not a wider pass.
     */
    private fun publishFaceSeries(fiat: List<String>, days: Int) {
        if (fiat.isEmpty()) return
        val today = PriceHistoryProvider.todayUtcDay()
        val range = days.coerceAtLeast(1)
        val points = ArrayList<Pair<Long, Double>>(range)
        for (d in today - range + 1L..today) points.add(d to 1.0)
        val entry = DailyPrices(today, points)
        // Published at once: a fiat-only request completes synchronously.
        synchronized(lock) { history.value = history.value + fiat.associateWith { entry } }
    }

    /** Where a pass symbol's daily closes come from. */
    internal data class Sources(
        /** The EUR buffer: face value, no source. */
        val face: List<String>,
        /** Foreign fiat cash (USD, GBP, ...): the `<CUR>EUR=X` daily table. */
        val fiatFx: List<String>,
        /** ISIN wallets: the stock quotes' daily closes. */
        val securities: List<String>,
        /** Coins: the crypto history chain. */
        val coins: List<String>,
    )

    internal fun sources(symbols: List<String>): Sources {
        val (fiat, assets) = symbols.partition(FiatCash::isFiat)
        val (face, fx) = fiat.partition { it == FIAT_SYMBOL }
        val (securities, coins) = assets.partition(Securities::isIsin)
        return Sources(face, fx, securities, coins)
    }

    /**
     * Publishes foreign fiat cash at its daily EUR rate - the table the
     * core converts rows with - so a USD wallet is valued on every day, not
     * only at today's rate. Blocking refresh off the caller (TTL-guarded).
     */
    private fun publishFiatFx(codes: List<String>) {
        if (codes.isEmpty()) return
        scope.launch {
            publishCached(
                codes,
                cached = { codes.associateWith { FiatCash.dailyEur(it).orEmpty() } },
                refresh = {
                    codes.forEach(StockPriceStore::refreshFxSync)
                    CoreService.repostIfQuotesMoved()
                },
                publish = ::addSymbol,
            )
        }
    }

    /** Fetches (blocking, off the caller) and publishes the securities' daily EUR closes. */
    private fun publishSecurities(isins: List<String>) {
        if (isins.isEmpty()) return
        scope.launch {
            publishCached(
                isins,
                cached = StockPriceStore::quotedHistory,
                refresh = {
                    StockPriceStore.refreshSync(isins)
                    CoreService.repostIfQuotesMoved()
                },
                publish = ::addSymbol,
            )
        }
    }

    /**
     * The stored closes of [symbols] at once (any age), then again after the
     * blocking [refresh]: a start draws from disk, not from the network.
     */
    internal fun publishCached(
        symbols: List<String>,
        cached: () -> Map<String, List<Pair<Long, Double>>>,
        refresh: () -> Unit,
        publish: (String, DailyPrices) -> Unit,
    ) {
        fun publishAll() {
            val today = PriceHistoryProvider.todayUtcDay()
            val history = cached()
            for (symbol in symbols) {
                val points = history[symbol].orEmpty()
                if (points.isNotEmpty()) publish(symbol, DailyPrices(today, points))
            }
        }
        publishAll()
        refresh()
        publishAll()
    }

    /**
     * Atomic map update: a superseded pass may still finish its in-flight
     * symbol while the replacement's cache burst is already publishing.
     */
    private fun addSymbol(symbol: String, entry: DailyPrices) = synchronized(lock) {
        pendingHistory[symbol] = entry
        scheduleFlush()
    }

    private fun addProgress(value: Pair<Int, Int>) = synchronized(lock) {
        pendingProgress = value
        scheduleFlush()
    }

    /** A pass start / end: written at once, and no older batched count may follow it. */
    private fun setProgressNow(value: Pair<Int, Int>) = synchronized(lock) {
        pendingProgress = null
        progress.value = value
    }

    private fun addIntraday(symbol: String, entry: IntradayHistory.IntradayData) = synchronized(lock) {
        pendingIntraday[symbol] = entry
        scheduleFlush()
    }

    /** Caller holds the lock. */
    private fun scheduleFlush() {
        if (flushScheduled) return
        flushScheduled = true
        scope.launch {
            delay(PUBLISH_INTERVAL_MS)
            flush()
        }
    }

    /** Publishes the batched symbols (one state write per map). */
    private fun flush() = synchronized(lock) {
        flushScheduled = false
        if (pendingHistory.isNotEmpty()) {
            history.value = history.value + pendingHistory
            pendingHistory.clear()
        }
        if (pendingIntraday.isNotEmpty()) {
            intraday.value = intraday.value + pendingIntraday
            pendingIntraday.clear()
        }
        pendingProgress?.let { progress.value = it }
        pendingProgress = null
    }

    /** Forgets the closes and that they were fetched: the next request asks for them again. */
    fun reset(): Unit = synchronized(passLock) {
        job?.cancel()
        passNumber++
        joined.clear()
        passSymbols = emptyList()
        passIntradaySymbols = null
        passDays = 0
        passAnchorDay = Long.MIN_VALUE
        passCompletedDay = -1L
        passCompletedAtMs = 0L
        retryAtMs = 0L
        running.value = false
        progress.value = null
        resetPublished()
    }

    /** A different export: neither the published nor the batched maps describe it. */
    private fun resetPublished() = synchronized(lock) {
        pendingHistory.clear()
        pendingIntraday.clear()
        history.value = emptyMap()
        intraday.value = emptyMap()
    }
}
