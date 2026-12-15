package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.MappingPreview
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.ManualTxLine
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetStore
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The two unpriced chart series of the C++ core, posted next to the card
 * map on every C++-path post. Single source of truth for the parse-screen
 * chart panel: a recreated screen refills its panel from the replayed
 * post, exactly like the cards.
 *
 * @property daily  daily accounting series: "series;YYYY-MM-DD;value"
 *                  lines (series = spent|value|pl|bonus), oldest first;
 *                  value/pl/bonus are EUR at the CURRENT prices and the
 *                  last point of each equals the matching card total.
 * @property wallet per-wallet series (historical chart pricing):
 *                  "CURRENCY;YYYY-MM-DD;runningBalance;runningBonus" token
 *                  lines, unpriced - the chart code values each point at
 *                  the prices valid at its time.
 */
data class ChartSeries(
    val daily: List<String>,
    val wallet: List<String>,
    /** The core's zero-cost coin movements (`TransferCost` prices them). */
    val uncosted: List<String> = emptyList(),
)

/**
 * The app-scoped host of the C++ core: one instance per process, created
 * on first use and never torn down (the class name is the JNI contract —
 * every native symbol is mangled from it). Each entry point queues its
 * work on the single cpp-core thread; nothing depends on an Android
 * component being alive.
 */
class CoreService private constructor() {

    internal val scope = coreScope(coreDispatcher) { e ->
        FileLog.e(TAG, "Core job failed: ${e.javaClass.name}: ${e.message}")
        errorCounter.post((errorCounter.value ?: 0) + 1)
    }

    fun dispatchFastStart() {
        scope.launch { handleStartService() }
    }

    fun dispatchSavedModel() {
        scope.launch { ensureLiveCore() }
    }

    fun dispatchImport(data: ArrayList<String>?, fileName: String?, mode: Int) {
        scope.launch { handleImport(data, fileName, mode) }
    }

    fun dispatchCombined(fileNames: List<String>, mode: Int) {
        scope.launch {
            FileLog.i(TAG, "Parsing combined import: ${fileNames.size} file(s), mode $mode")
            parseCombinedSelection(ArrayList(fileNames), mode)
        }
    }

    fun dispatchLoadFromCloud() {
        scope.launch { handleLoadFromCloud() }
    }

    fun dispatchSaveToCloud() {
        scope.launch { handleSaveDataToFirebase() }
    }

    /**
     * A live core for a manual entry outside an import - a cold start
     * without fast start, or a user with no import at all: the stored
     * state is loaded (its sheet holds the entries), else an empty core is
     * installed for the first entry to build on. Core thread.
     */
    private fun ensureLiveCore() {
        if (isRunning) return
        if (File(savePath, "state").exists()) {
            if (init(logFilePath, savePath)) {
                isRunning = true
                checkAndSetModes()
                // The screens open before this load (a tab restored after
                // process death never runs the overview's price pass): post
                // the loaded model, or they keep their empty state.
                provideDataToActivity()
                resumeNativeFx()
            }
        } else {
            init(logFilePath, "")
        }
    }

    /** After a manual entry changed the ledger: modes, store, post (core thread). */
    private fun afterManualChange() {
        // The first entry of a manual-only user makes the ledger live.
        if (getModes() > 0) isRunning = true
        checkAndSetModes()
        if (!save(savePath)) FileLog.w(TAG, "Saving the C++ state after a manual entry failed.")
        provideDataToActivity()
    }

    internal fun checkAndSetModes() {
        when (getModes()) {
            1 -> {
                hasCryptoTx = true
                hasCardTx = false
            }

            2 -> {
                hasCryptoTx = false
                hasCardTx = true
            }

            3 -> {
                hasCryptoTx = true
                hasCardTx = true
            }

            // No rows left (the last manual entry deleted): no scope.
            else -> {
                hasCryptoTx = false
                hasCardTx = false
            }
        }
    }


    /**
     * The held symbols (the core's currency list, INCLUDING the internal
     * "EUR" cash buffer). Runs on the cpp-core thread (the JNI rule) -
     * callers go through the companion wrappers that hop onto that
     * thread.
     */
    internal fun heldCurrencies(): List<String> =
        getCurrencies()?.toList() ?: emptyList()

    /**
     * Pushes prices into the core in [currencies] order (the setPrice
     * contract: same order as the held list). Runs on the cpp-core
     * thread (the JNI rule).
     */
    internal fun pushPricesToCore(currencies: List<String>, prices: Map<String, Double>) {
        setPrice(Array<Double>(currencies.size) { index -> prices[currencies[index]] ?: 0.0 })
    }

    external fun init(logFilePath: String, savePath: String): Boolean
    /** The core parse mode [lines] (header + first data row) ask for; -1 = undecided. */
    external fun detectMode(lines: Array<String>): Int
    external fun getFailedLines(): Int
    external fun wasLastParseBudgetCut(): Boolean
    external fun getLastParseUnprocessedRows(): Int

    external fun initWithData(
        data: Array<String>,
        dataSize: Int,
        mode: Int,
        logFilePath: String,
        parseBudgetMs: Long
    ): Boolean

    external fun appendWithData(
        data: Array<String>,
        dataSize: Int,
        mode: Int,
        logFilePath: String,
        parseBudgetMs: Long
    ): Boolean

    external fun getDuplicateSkips(): Long

    external fun save(savePath: String): Boolean
    external fun load(savePath: String)

    external fun getModes(): Int

    external fun setWalletData(walletData: Array<String>)
    external fun setTransactionData(transactionData: Array<String>)
    external fun setCardWalletData(cardWalletData: Array<String>)
    external fun setCardTransactionData(cardTransactionData: Array<String>)
    external fun clearAll()

    external fun calculateWalletBalances()

    external fun getCurrencies(): Array<String>?

    external fun setPrice(prices: Array<Double>)

    external fun getTotalMoneySpent(): Double
    external fun getValueOfAssets(): Double
    external fun getTotalBonus(): Double

    /**
     * getTotalValueOfAssetsCard
     */
    external fun getTotalMoneySpentCard(): Double

    external fun getTransactionsAsString(): Array<String>?
    external fun getWalletsAsString(): Array<String>?

    external fun getCardTransactionsAsStrings(): Array<String>?
    external fun getCardWalletsAsStrings(): Array<String>?

    external fun getValueOfAssetsByWID(walletID: Int): Double
    external fun getTotalBonusByWID(walletID: Int): Double
    external fun getMoneySpentByWID(walletId: Int): Double


    companion object {

        private const val TAG = "CoreService"
        private const val CORE_THREAD_NAME = "cpp-core"

        // Hard wall-clock budget for one full parse in the C++ core: comfortably
        // above a real parse (the 2444-line BlockPit export takes well under a
        // second) and far below the 5-minute UI watchdog.
        internal const val PARSE_BUDGET_MS = 120_000L

        external fun getDailySeries(): Array<String>?

        external fun getDailyWalletSeries(): Array<String>?

        /** Coin movements booked without a cost: "CURRENCY;YYYY-MM-DD;qty" per wallet and day. */
        external fun getUncostedLegs(): Array<String>?

        /**
         * Money spent bucketed into fixed [windowSeconds] slots from the
         * epoch (UTC): "YYYY-MM-DD HH:MM;value" lines (flow), oldest first.
         * [fromEpoch] (0 = no limit) suppresses slots starting before it.
         * The 15-min and 6-hour chart frames run this with
         * fromEpoch = 0 - the P/L inception reference and the Σ view need
         * the pre-window slots; the JVM windows the visible flow line with
         * ChartData.windowedSpentFlow. Only non-zero-flow slots are
         * emitted, so the transfer stays sparse for long exports. Runs on
         * the cpp-core thread.
         */
        suspend fun subDailySpentSeries(windowSeconds: Int, fromEpoch: Long): List<String> =
            withContext(coreDispatcher) {
                if (!isRunning) return@withContext emptyList()
                getSubDailySpentSeries(windowSeconds, fromEpoch)?.toList() ?: emptyList()
            }

        private external fun getSubDailySpentSeries(
            windowSeconds: Int,
            fromEpoch: Long,
        ): Array<String>?

        /**
         * Per-wallet UNPRICED token series in fixed [windowSeconds] slots:
         * "CURRENCY;YYYY-MM-DD HH:MM;runningBalance;runningBonus" (the
         * windowed sibling of [dailyWalletSeries]). Same scope, running state
         * carries across gaps and across the [fromEpoch] cut. The chart code
         * prices each point with the price valid at the slot.
         *
         * A LIMITED window (grid-aligned [fromEpoch] > 0, a
         * multiple of windowSeconds) additionally OPENS with one line per
         * currency whose running position is non-zero at the window start
         * (the pre-cut state at the fromEpoch slot key, before that slot's
         * own deltas) - without it, a position held before the window would
         * be unrecoverable (the rows carry running values, not deltas). A
         * fully stale export yields only those opening lines; [fromEpoch] =
         * 0 emits no opening line.
         *
         * Runs on the cpp-core thread.
         */
        suspend fun subDailyWalletSeries(windowSeconds: Int, fromEpoch: Long): List<String> =
            withContext(coreDispatcher) {
                if (!isRunning) return@withContext emptyList()
                getSubDailyWalletSeries(windowSeconds, fromEpoch)?.toList() ?: emptyList()
            }

        private external fun getSubDailyWalletSeries(
            windowSeconds: Int,
            fromEpoch: Long,
        ): Array<String>?

        /**
         * The static baseline EUR price for [symbol] (the C++ canon -
         * the single source of the 144-symbol offline table); 0.0 for
         * unknown symbols. The one native that does NOT go through the
         * cpp-core thread: the C++ side is a stateless table read (no
         * DataHolder, no logging), so calling it directly keeps main-thread
         * callers from waiting behind an import. The caller ([AssetValue])
         * memoizes per symbol (the table is read-only for the process
         * lifetime).
         */
        fun staticBaselinePrice(symbol: String): Double =
            if (isCoreInitialized) getStaticPrice(symbol) else 0.0

        private external fun getStaticPrice(symbol: String): Double

        /**
         * The user-owned balance sheet (liabilities): user-maintained
         * entries whose current balance the CORE computes (closed-form
         * amortization) and which the CORE persists in its own save
         * (the additive v5 section - the app has no separate store for
         * it). The serde line is the contract (see the core's
         * BalanceSheet.h); [LiabilityLine] builds and parses it on the
         * JVM. The core triggers its own (atomic) save on a mutation
         * when a save dir is known, so an entry survives the next cold
         * start without any extra save here. Runs on the cpp-core
         * thread; a rejected line is reported as false (the sheet stays
         * untouched).
         */
        // The sheet calls load the stored core first when it is not live yet
        // (a launch that showed the persisted snapshot only): otherwise the
        // core has no sheet and every edit is refused.
        fun sheetUpsert(line: String): Boolean = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread false
            instance.ensureLiveCore()
            sheetSet(line)
        }

        /** [sheetUpsert] into the core an import just built: no stored state is loaded over it. */
        internal fun sheetUpsertBuilt(line: String): Boolean = onCoreThread { sheetSet(line) }

        fun sheetDeleteEntry(kindId: String): Boolean = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread false
            instance.ensureLiveCore()
            sheetDelete(kindId)
        }

        fun sheetLines(kind: String): List<String> = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread emptyList()
            instance.ensureLiveCore()
            sheetList(kind)?.toList() ?: emptyList()
        }

        /**
         * Adds or replaces a manual transaction ([ManualTxLine]). The core
         * re-mirrors the entry into its ledger, so the whole model is
         * stored and re-posted afterwards like after an import. false = the
         * core rejected the line (nothing changed).
         */
        fun manualUpsert(line: String): Boolean = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread false
            instance.ensureLiveCore()
            sheetSet(line).also { if (it) instance.afterManualChange() }
        }

        /** Which export a history file is (its header, else the user's pick); null = unknown. */
        fun fileType(fileName: String): AppType? = onCoreThread { instance.typeOfFile(fileName) }

        /** Deletes the manual transaction [id]; see [manualUpsert]. */
        fun manualDelete(id: String): Boolean = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread false
            instance.ensureLiveCore()
            sheetDelete(ManualTxLine.KIND + id).also { if (it) instance.afterManualChange() }
        }

        /**
         * A computed read view of the core ("SPEND;2026-11", "RECURRING",
         * see the core's DataHolder::query) - the stored core is loaded
         * first when not live, so the spending screen works after a cold
         * start too. Empty when nothing is available.
         */
        fun query(q: String): List<String> = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread emptyList()
            instance.ensureLiveCore()
            coreQuery(q)?.toList() ?: emptyList()
        }

        private external fun coreQuery(query: String): Array<String>?

        /**
         * The core log's level for this process (2 = VERBOSE .. 6 = ERROR,
         * the default 3); [level] null only reads it. null = no core.
         */
        fun coreLogLevel(level: Int? = null): Int? = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread null
            coreQuery(if (level == null) "LOGLEVEL" else "LOGLEVEL;$level")?.firstOrNull()?.toIntOrNull()
        }

        /**
         * Hands the EUR histories of non-EUR native currencies to the core
         * ("CUR;YYYY-MM-DD;eurPerUnit", the whole table): the next CDC
         * parse books those exports in EUR. Needs no live core.
         */
        internal fun setFxRates(lines: List<String>): Int = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread 0
            coreQuery("FXSET;" + lines.joinToString("|"))?.firstOrNull()?.toIntOrNull() ?: 0
        }

        /** Native currency → CDC rows the live model still holds unconverted (no rate). */
        internal fun fxNeeds(): Map<String, Int> = onCoreThread {
            if (!isCoreInitialized || !isRunning) return@onCoreThread emptyMap()
            coreQuery("FXNEEDS")?.mapNotNull { line ->
                val parts = line.split(';')
                parts.getOrNull(1)?.toIntOrNull()?.let { parts[0] to it }
            }?.toMap() ?: emptyMap()
        }

        /** The manual transaction lines (the stored core is loaded first when not live). */
        fun manualLines(): List<String> = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread emptyList()
            instance.ensureLiveCore()
            sheetList(ManualTxLine.KIND)?.toList() ?: emptyList()
        }

        /**
         * The net-worth snapshot line(s) of the core's balance sheet (the
         * read-only contract the net-worth screen shows; [NetWorthSnapshot]
         * parses the NW line on the JVM). The values are CORE-computed -
         * the core's own current EUR wallet value (the internal EUR cash
         * buffer INCLUDED), the declared asset sum and the current
         * liability balances - so the display cannot drift from the core.
         * Runs on the cpp-core thread; EMPTY when no live core (the
         * not-ready window, the screen hides its card then).
         */
        fun netWorthSnapshot(): List<String> = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread emptyList()
            sheetSnapshot()?.toList() ?: emptyList()
        }

        /** The per-wallet daily series of the live core (empty without one); joins the cpp-core thread. */
        fun walletSeries(): List<String> = onCoreThread {
            if (isRunning) getDailyWalletSeries()?.toList() ?: emptyList() else emptyList()
        }

        /** The securities still held (a position sold to 0 needs no quote); joins the cpp-core thread. */
        fun openSecurities(): List<String> =
            runCatching { query("OPEN") }
                .onFailure { FileLog.w(TAG, "OPEN query failed, no securities refreshed: $it") }
                .getOrDefault(emptyList()).filter(Securities::isIsin)

        /**
         * The stock price pass: refreshes the holdings' quotes (blocking
         * network - call off the main and cpp-core threads) and pushes the
         * cached prices into the core. Returns true when a price changed.
         */
        fun refreshStockPricesSync(): Boolean = QuoteStores.refreshAll(listOf(StockQuotes))

        /** Pushes one store's cached quotes into the core (the cpp-core thread). */
        internal fun pushQuotes(store: QuoteStore) {
            onCoreThread {
                if (isCoreInitialized) store.pushToCore(instance)
            }
        }

        private val stockPassRunning = java.util.concurrent.atomic.AtomicBoolean(false)
        private val stockScope = coreScope(Dispatchers.IO) { e ->
            FileLog.e(TAG, "Stock price pass failed: ${e.javaClass.name}: ${e.message}")
        }

        /** Runs [refreshStockPricesSync] in the background, at most one at a time. */
        fun launchStockPricePass() {
            if (!stockPassRunning.compareAndSet(false, true)) return
            stockScope.launch {
                try {
                    refreshStockPricesSync()
                } finally {
                    stockPassRunning.set(false)
                }
            }
        }

        /**
         * The full CSV export of the core state as ONE file string (the
         * core owns the serializer and the WHOLE format: header, the
         * 9-column transaction table of every wallet, the balance-sheet
         * section and the export stamp). The caller is a byte-transport
         * only - write the bytes verbatim. Runs on the cpp-core thread;
         * EMPTY when no live core (the not-ready window).
         */
        fun csvExport(): String? = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread null
            exportCsv()
        }

        /**
         * The held symbols a price alert may target: the core's
         * currency list minus the internal "EUR" cash buffer (an alert
         * on the cash buffer is meaningless - its price is pinned to
         * 1.0). Runs on the cpp-core thread; empty when the core is
         * not live.
         */
        fun heldAlertSymbols(): List<String> = onCoreThread {
            if (!isRunning) return@onCoreThread emptyList()
            instance.heldCurrencies().filter { it != "EUR" }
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
        /**
         * The held symbols for a background price pass. With no model in
         * this process (the app was closed: the worker started it), the
         * core is loaded from its save files first — only when the user
         * opted into an on-device model ("Store data local"). Empty when
         * nothing is or can be loaded. Runs on the cpp-core thread.
         */
        fun symbolsForBackgroundPass(): List<String> = onCoreThread {
            if (!isRunning) {
                if (!isCoreInitialized || !StartupPrefs.isDataLocal) {
                    return@onCoreThread emptyList()
                }
                if (!instance.loadFromSaveForBackground()) return@onCoreThread emptyList()
            }
            instance.heldCurrencies().filter { it != "EUR" }
        }

        /** Re-posts the live state so the pre-formatted amounts follow a new display currency. */
        fun repostForDisplay() = onCoreThread {
            if (isRunning) instance.provideDataToActivity()
        }

        fun alertPass(): List<String> = onCoreThread {
            if (!isRunning) return@onCoreThread emptyList()
            if (instance.heldCurrencies().isEmpty()) return@onCoreThread emptyList()
            QuoteStores.pushAll(instance)
            alertCheck()?.toList() ?: emptyList()
        }

        /**
         * The core's portfolio-return metric (TWR + MWR/IRR): the
         * two-line metric result for the priced daily series lines
         * (`R;<YYYY-MM-DD>;<V>;<CF>` - the core's metric contract owns
         * the line format, the period/skip guards and the INSUFFICIENT
         * markers). The math is pure core side; the lines are the only
         * input. Returns the two metric lines (TWR first), EMPTY when
         * no line of [series] is valid. Runs on the cpp-core thread.
         */
        fun returnMetrics(series: List<String>): List<String> = onCoreThread {
            val result = computeReturns(series.joinToString("\n")) ?: ""
            if (result.isEmpty()) emptyList() else result.split("\n")
        }

        /**
         * The "delete all data" action (the in-app data-deletion
         * entry point): runs every [DataWipe.STEPS] exactly in order,
         * one side effect per step. The core step is the single
         * cpp-core-thread section (the TM reset + the re-post of the
         * emptied state); every other step is a plain file / DB / store
         * operation off that thread.
         *
         * A failing step does NOT abort the rest of the wipe: the
         * stores are independent (one failing store must not leave the
         * caches and the history behind), and the result reports what
         * the core step managed to clear. The Firebase account and its
         * cloud document are NOT touched - the wipe is client-side
         * state only (the account-delete path owns the cloud side).
         */
        suspend fun deleteAllData(): DataWipe.Result {
            // First: a fetch already on the network drops its answer instead
            // of writing the caches deleted below back.
            WipeEpoch.bump()
            var coreStateCleared = false
            var filesDeleted = 0
            for (step in DataWipe.STEPS) {
                when (step) {
                    DataWipe.Step.CORE_STATE ->
                        coreStateCleared = onCoreThread {
                            // The user's sheet (liabilities, goals, alerts,
                            // manual rows, ...) lives beside the import
                            // state, which clearAll keeps it through: it
                            // is emptied on its own, also without an import.
                            if (isCoreInitialized) sheetClear()
                            if (isCoreInitialized && isRunning) {
                                instance.clearAll()
                                // The mode flags mirror the core's
                                // getModes(): after the reset both
                                // scopes are gone (companion state -
                                // [checkAndSetModes] sets them the same way).
                                hasCryptoTx = false
                                hasCardTx = false
                                // The Kotlin-side per-import state of the
                                // LAST parse is stale after the reset
                                // (the core resets its own at the start
                                // of the next parse, which no longer
                                // describes a wiped app).
                                lastFailedLines = 0
                                lastParseBudgetCut = false
                                lastParseUnprocessedRows = 0
                                lastDuplicateSkips = 0L
                                // Converge the UI: post the emptied core
                                // state so the screens hold the
                                // no-data state instead of the model
                                // that was just wiped.
                                instance.provideDataToActivity()
                                true
                            } else {
                                FileLog.w(
                                    TAG,
                                    "deleteAllData: no live core to clear - the on-disk stores are wiped anyway.",
                                )
                                false
                            }
                        }

                    DataWipe.Step.CORE_SAVE_FILES,
                    DataWipe.Step.PRICE_CACHE_FILES,
                    DataWipe.Step.HISTORY_FILES ->
                        withContext(Dispatchers.IO) {
                            filesDeleted += when (step) {
                                // The whole fast-start save dir (the core
                                // writes exactly its three state files
                                // there; deleting the directory content
                                // covers any of them present).
                                DataWipe.Step.CORE_SAVE_FILES ->
                                    File(savePath).listFiles()
                                        ?.filter { it.isFile }
                                        ?.count { it.delete() } ?: 0

                                DataWipe.Step.PRICE_CACHE_FILES ->
                                    DataWipe.PRICE_CACHE_FILE_NAMES.count {
                                        File(App.instance.filesDir, it).delete()
                                    }

                                // The upload history list is exactly the
                                // CSV files in the app's files dir (the
                                // history dialog lists the same set).
                                else ->
                                    App.instance.filesDir
                                        .listFiles { f -> f.isFile && f.name.endsWith(".csv") }
                                        ?.count { it.delete() } ?: 0
                            }
                        }

                    DataWipe.Step.LEGACY_DB ->
                        withContext(Dispatchers.IO) { App.deleteLegacyDatabase(App.instance) }

                    DataWipe.Step.DATASTORE -> PreferenceHelper.clearAllStored(App.instance)

                    DataWipe.Step.PRICE_CACHE_MEMORY -> {
                        QuoteStores.clearAll()
                        // The coin logos are a price-side cache too (re-fetched on demand).
                        withContext(Dispatchers.IO) { AssetLogos.wipe(App.instance) }
                    }

                    DataWipe.Step.SYNC_SOURCES ->
                        withContext(Dispatchers.IO) {
                            filesDeleted += listOf(SyncStore.STATE_FILE, SyncStore.SECRET_FILE)
                                .count { File(App.instance.filesDir, it).delete() }
                        }

                    DataWipe.Step.WIDGET_SNAPSHOT ->
                        withContext(Dispatchers.IO) {
                            if (WidgetStore.clear(App.instance)) filesDeleted++
                        }

                    // Emptied, not deleted: both writers append to the
                    // open path, so a truncated file keeps working.
                    DataWipe.Step.LOGS ->
                        withContext(Dispatchers.IO) {
                            runCatching { FileLog.clearLog() }
                            runCatching {
                                val coreLog = File(logFilePath)
                                if (coreLog.exists()) coreLog.writeText("")
                            }
                        }
                }
            }
            return DataWipe.Result(coreStateCleared, filesDeleted)
        }

        private external fun sheetSet(line: String): Boolean

        private external fun sheetDelete(kindId: String): Boolean

        private external fun sheetClear()

        private external fun sheetList(kind: String): Array<String>?

        private external fun sheetSnapshot(): Array<String>?


        private external fun exportCsv(): String?

        private external fun alertCheck(): Array<String>?

        private external fun computeReturns(series: String): String?

        private external fun previewMapped(lines: Array<String>, profile: String): Array<String>?

        private external fun mappedBuiltins(): Array<String>?

        /** [lines] read through [profile] as the core would import them; null = the core rejected the profile. */
        fun mappingPreview(lines: List<String>, profile: MappingProfile): MappingPreview? = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread null
            MappingPreview.parse(previewMapped(lines.toTypedArray(), profile.toLine())?.toList().orEmpty())
        }

        /** The core's built-in mapping profiles. */
        fun builtinProfiles(): List<MappingProfile> = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread emptyList()
            mappedBuiltins()?.mapNotNull { MappingProfile.fromLine(it) }.orEmpty()
        }

        /** The user's saved mapping profiles (the core's sheet). */
        fun userProfiles(): List<MappingProfile> =
            if (isCoreInitialized) sheetLines("MP").mapNotNull { MappingProfile.fromLine(it) } else emptyList()

        /**
         * All core work - and in particular every JNI call into the C++
         * core - runs on this single "cpp-core" thread. The C++
         * TransactionManager is not thread-safe, so the whole JNI surface
         * must stay on one thread; heavy Kotlin-core work (parsing, DB
         * saves) uses it as well.
         *
         * APP-LIFETIME INVARIANT: created once per process and NEVER shut
         * down. The C++ state lives for the process lifetime on this
         * thread; a mid-process shutdown would silently wedge every later
         * import (tasks queue on a dead executor, never dispatched, no
         * error, no log). The thread is a daemon, so it costs nothing at
         * process exit.
         */
        internal val coreExecutor = Executors.newSingleThreadExecutor {
            Thread(it, CORE_THREAD_NAME).apply { isDaemon = true }
        }
        internal val coreDispatcher: CoroutineDispatcher = coreExecutor.asCoroutineDispatcher()

        // Lines skipped by the C++ core in the last import (mirrors the
        // Kotlin core's amountTxFailed)
        @Volatile internal var lastFailedLines: Int = 0

        // The hard parse budget cut the last import short (per-parse core
        // state, read on the core thread right after the import). With
        // [lastParseUnprocessedRows] > 0 the parser stopped reading the
        // input; with 0 the wallet aggregation stopped. The core resets
        // both at the start of every parse.
        @Volatile internal var lastParseBudgetCut: Boolean = false
        @Volatile internal var lastParseUnprocessedRows: Int = 0

        // Duplicate rows the C++ core skipped in the LAST COMBINED
        // import (the fresh-TM counter; every plain single import
        // resets it to 0, the manager is new after each init).
        @Volatile internal var lastDuplicateSkips: Long = 0L

        /**
         * Runs [block] on the core thread, blocking the caller until it
         * returns. Passes through when already on the core thread.
         *
         * @throws CoreBusyException when the core thread did not answer
         *   in 30 s (a long import holds it); a block that had not
         *   started yet is dropped. Screen callers go through [coreOrBusy].
         */
        fun <T> onCoreThread(block: () -> T): T {
            if (Thread.currentThread().name == CORE_THREAD_NAME) return block()
            val future = coreExecutor.submit(block)
            val error = try {
                return future.get(30, java.util.concurrent.TimeUnit.SECONDS)
            } catch (e: java.util.concurrent.ExecutionException) {
                e.cause ?: e
            } catch (e: java.util.concurrent.TimeoutException) {
                future.cancel(false)
                CoreBusyException(e)
            }
            throw error
        }

        @Volatile var isCoreInitialized = false

        /** The process-wide core host (created on first use, never torn down). */
        private val instance: CoreService by lazy { CoreService() }

        /** The price-cache generation the last core post was priced with. */
        @Volatile internal var postedPriceGeneration = -1L

        /**
         * Re-runs the core price pass (re-price + re-post) on a screen
         * resume when the shown figures are outdated: the cache is past
         * its 5-minute TTL (the pass fetches fresh values), or it already
         * holds newer values than the last post (the background worker
         * refreshes the cache but never posts — without this the
         * core-pinned figures would wait for a re-parse or restart).
         * The provider-side cooldowns make the fetch a fast-fail, not a storm.
         */
        fun refreshPricesIfStale() {
            val assetValues = AssetValue.getInstance()
            val repost = PriceRepost.shouldRepost(
                cacheEmpty = assetValues.cacheKeys().isEmpty(),
                hasFreshPrices = assetValues.hasFreshPrices(),
                cacheGeneration = assetValues.priceGeneration(),
                postedGeneration = postedPriceGeneration,
            )
            // The stock quotes have their own TTL inside the store.
            launchStockPricePass()
            if (!repost) return
            FileLog.d(TAG, "Shown prices outdated; re-running the price pass.")
            coreExecutor.submit { instance.provideDataToActivityFromCppCore() }
        }
        @Volatile var isInitialized = false

        @Volatile var isRunning = false

        @Volatile var hasCardTx = false
        @Volatile var hasCryptoTx = false

        val parsedDataFeed = CoreFeed<ParseData>()
        val chartSeriesFeed = CoreFeed<ChartSeries>()
        val walletsFeed = CoreFeed<ArrayList<Wallet>>()
        val outsideWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        val cardWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        val allWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        val walletNames = CoreFeed<Array<String?>>()
        val transactionsFeed = CoreFeed<ArrayList<Transaction>>()
        val cardTransactionsFeed = CoreFeed<ArrayList<CroCardTransaction>>()
        val assetMaps = CoreFeed<ArrayList<AssetEntry>>()
        val errorCounter = CoreFeed<Int>()
        var priceProvider: AssetValue = AssetValue.getInstance()
        @Volatile var user = FirebaseAuth.getInstance().currentUser

        val path: String
            get() = App.instance.filesDir.absolutePath
        /**
         * Directory of the persisted C++ state (fast start).
         * Trailing slash required: the core writes `<dirPath> +
         * "wallets" | "cardWallets" | "state"`.
         */
        val savePath: String
            get() = "$path/save/"
        val logFilePath: String
            get() = "$path/log/core.log"

        init {
            assetMaps.post(ArrayList())
            //mkdir for save
            try {
                System.loadLibrary("cdcsvparser")
                isCoreInitialized = true
                isInitialized = true
                FileLog.d(TAG, "Core library loaded.")
            } catch (e: UnsatisfiedLinkError) {
                FileLog.e(TAG, "Failed to load native library: ${e.message}")
            }
        }

        /**
         * Fast start: load the persisted core state, post it, then re-parse
         * the newest imported CSV in the background (see handleStartService).
         */
        fun fastStart() {
            FileLog.i(TAG, "Core dispatch: fast start")
            instance.dispatchFastStart()
        }

        /** Loads and posts the saved model when no core is live (no CSV re-parse). */
        fun loadSavedModel() {
            FileLog.i(TAG, "Core dispatch: saved model")
            instance.dispatchSavedModel()
        }

        /**
         * Imports one CSV: [fileName] (a file in the app's private storage)
         * or the raw [data] lines. [mode] is the settings' AppType ordinal,
         * the fallback when the content has no distinctive header.
         */
        fun importData(data: ArrayList<String>?, mode: Int, fileName: String? = null) {
            check(data != null || fileName != null) {
                "importData needs data or a file name"
            }
            FileLog.i(TAG, "Core dispatch: import ${fileName ?: "${data?.size} lines"}")
            instance.dispatchImport(data, fileName, mode)
        }

        /**
         * Imports one history file INTO the model (the other part's files
         * stay - see [handleFileImport]); [mode] = the fallback type.
         */
        fun importFile(fileName: String, mode: Int) {
            FileLog.i(TAG, "Core dispatch: file import $fileName")
            instance.scope.launch { instance.handleFileImport(fileName, mode) }
        }

        /** [importFile], waiting for it (a background sync: the process may end right after). */
        fun importFileBlocking(fileName: String, mode: Int) = onCoreThread {
            FileLog.i(TAG, "Core dispatch: file import $fileName (sync)")
            instance.handleFileImport(fileName, mode)
        }

        /**
         * Empties the imported ledger when the model's last file is gone;
         * the balance sheet and its manual rows stay (core thread).
         */
        fun clearImported() = onCoreThread {
            if (!isCoreInitialized || !isRunning) return@onCoreThread
            FileLog.i(TAG, "Core dispatch: imported data cleared (no model file left)")
            instance.clearAll()
            // Re-mirrors the sheet's manual rows into the emptied ledger.
            instance.calculateWalletBalances()
            hasCryptoTx = false
            hasCardTx = false
            instance.checkAndSetModes()
            instance.replaceClearsCombinedState()
            if (!instance.save(savePath)) FileLog.w(TAG, "Saving the cleared C++ state failed.")
            instance.provideDataToActivity()
        }

        /** True when neither [fileName]'s content nor an earlier pick decides its type (core thread). */
        fun fileTypeUndecided(fileName: String): Boolean = onCoreThread {
            isCoreInitialized && instance.typeOfFile(fileName) == null
        }

        /**
         * A COMBINED multi-file import of history files (private storage):
         * the union model (init + dedup appends) is built on the cpp-core
         * thread. [mode] is the per-file fallback type.
         */
        fun importCombined(fileNames: List<String>, mode: Int) {
            check(fileNames.size >= 2) {
                "importCombined needs at least 2 file names"
            }
            FileLog.i(TAG, "Core dispatch: combined import of ${fileNames.size} files")
            instance.dispatchCombined(fileNames, mode)
        }

        /** Restores the model from the signed-in user's encrypted cloud document. */
        fun loadFromCloud() {
            FileLog.i(TAG, "Core dispatch: cloud load")
            instance.dispatchLoadFromCloud()
        }

        /**
         * Returns the typed wallet display state of the wallet (all rows
         * hidden when the wallet is not in the posted list yet - the old
         * emptyMap behavior).
         */
        fun getAssetMap(walletId: Int): WalletAssets {
            return assetMaps.value?.find { it.walletId == walletId }?.assets
                ?: WalletAssets()
        }


        /** Saves the current model to the signed-in user's encrypted cloud document. */
        fun saveToCloud() {
            if (isCoreInitialized) {
                FileLog.i(TAG, "Core dispatch: cloud save")
                instance.dispatchSaveToCloud()
                return
            }
            // The C++ core is the only save source: without the native
            // library there is nothing to save - the guarded refusal.
            FileLog.e(TAG, "Saving to Firebase needs the C++ core, which is unavailable.")
            errorCounter.post((errorCounter.value ?: 0) + 1)
        }

    }
}