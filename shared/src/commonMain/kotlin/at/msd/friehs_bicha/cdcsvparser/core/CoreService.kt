package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.ImportComposition
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.transactions.RowKeys
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.platform.homeWidgets
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

/**
 * The app-scoped host of the C++ core: one instance per process, created
 * on first use and never torn down. Each entry point queues its
 * work on the single cpp-core thread; nothing depends on an Android
 * component being alive.
 */
class CoreService private constructor() {

    internal val scope = coreScope(CoreThread.dispatcher) { e ->
        FileLog.e(TAG, "Core job failed: ${e::class.qualifiedName}: ${e.message}")
        errorCounter.post((errorCounter.value ?: 0) + 1)
    }

    init {
        // Before every other job of the process: the save may still be split between two folders.
        scope.launch { FullCopy.finishInterrupted() }
    }

    /** Queues work on the model; a wipe of all data in between drops it, or it would write the data back. */
    internal fun launchUnlessWiped(block: suspend CoroutineScope.() -> Unit) {
        val origin = JobOrigin.now()
        scope.launch {
            if (!origin.wiped) block() else FileLog.i(TAG, "All data was deleted; queued work dropped.")
        }
    }

    /** An import of the user's: counted when queued and when it runs, so its posts are told from an older one's. */
    private fun launchImport(block: suspend CoroutineScope.() -> Unit) {
        val number = imports.queue()
        val origin = JobOrigin.now()
        scope.launch {
            imports.begin(number)
            if (!origin.wiped) return@launch block()
            FileLog.i(TAG, "All data was deleted; queued import dropped.")
            imports.endWithoutPost(number)
        }
    }

    /**
     * A cloud load, counted like an import: [load] calls its argument once the
     * backup arrived, until then a post still shows the model from before.
     * A load that changed nothing and reported no error ends its run here.
     */
    private fun launchCloudLoad(load: suspend (onArrived: () -> Unit) -> Boolean) {
        val number = imports.queue()
        scope.launch {
            val errors = errorCounter.value
            if (!load { imports.begin(number) } && errorCounter.value == errors) imports.endWithoutPost(number)
        }
    }

    fun dispatchFastStart() {
        scope.launch { handleStartService() }
    }

    fun dispatchSavedModel() {
        scope.launch {
            // A background pass may have loaded the model already, without a post.
            if (isRunning && parsedDataFeed.value == null) provideDataToActivity() else ensureLiveCore()
        }
    }

    fun dispatchImport(data: ArrayList<String>?, fileName: String?, mode: Int) {
        launchImport { handleImport(data, fileName, mode) }
    }

    fun dispatchCombined(fileNames: List<String>, mode: Int, toCloud: Boolean) {
        launchImport {
            FileLog.i(TAG, "Parsing combined import: ${fileNames.size} file(s), mode $mode")
            val landed = parseCombinedSelection(ArrayList(fileNames), mode)
            if (toCloud) uploadAfter(landed, emptiedByUser = false)
        }
    }

    fun dispatchFileImport(fileName: String, mode: Int, toCloud: Boolean) {
        launchImport {
            val landed = handleFileImport(fileName, mode)
            if (toCloud) uploadAfter(landed, emptiedByUser = false)
        }
    }

    /**
     * Imports picked files one after the other, posted once at the end: a
     * post per file would show the first one's figures as the result. The
     * app's own export goes first, wherever the picker put it: it replaces
     * the model, so after another file it would drop that one's rows.
     * [pickedType] = the type the user chose for them; it is remembered
     * only for a file it could read, or the next pick is never asked again.
     */
    fun dispatchPicked(fileNames: List<String>, mode: Int, toCloud: Boolean, pickedType: AppType?) {
        launchImport {
            val ordered = ImportComposition.parseOrder(fileNames) { typeOfFile(it) }
            if (ordered == null) {
                FileLog.w(TAG, "Picked files: more than one own export, each a whole model; refused.")
                importFailed(ImportProblem.TwoOwnExports)
                return@launchImport
            }
            val landed = postOnce {
                ordered.map { name ->
                    val typeBefore = ImportPrefs.fileType(name)
                    if (pickedType != null) ImportPrefs.setFileType(name, pickedType)
                    val landed = handleFileImport(name, mode)
                    if (pickedType != null && !(landed && name in ImportPrefs.modelFiles)) {
                        if (typeBefore == null) ImportPrefs.forgetFileType(name) else ImportPrefs.setFileType(name, typeBefore)
                        MappedImport.unstage(name)
                    }
                    landed
                }
            }
            if (toCloud) uploadAfter(landed.any { it }, emptiedByUser = false)
        }
    }

    /**
     * Rebuilds the model without the files [removed]; its files are read when
     * the job runs, after the imports queued before it. [onRebuild] = files
     * are left and are read again now.
     */
    fun dispatchRemoveFiles(removed: Set<String>, mode: Int, toCloud: Boolean, onRebuild: () -> Unit) {
        launchUnlessWiped {
            val model = ImportPrefs.modelFiles
            if (model.none { it in removed }) return@launchUnlessWiped
            val remaining = model.filter { it !in removed && Path(AppDirs.filesDir, it).exists() }
            FileLog.i(TAG, "Model rebuild without ${removed.size} removed file(s): ${remaining.size} left")
            if (remaining.isEmpty()) {
                clearImported()
                if (toCloud) uploadAfter(landed = true, emptiedByUser = true)
                return@launchUnlessWiped
            }
            onRebuild()
            val landed = if (remaining.size == 1) {
                // The import adds to the recorded files, and a removed source's
                // file may still be on disk.
                ImportPrefs.modelFiles = remaining
                handleFileImport(remaining.single(), mode)
            } else {
                parseCombinedSelection(remaining, mode)
            }
            if (toCloud) uploadAfter(landed, emptiedByUser = false)
        }
    }

    /** True inside [postOnce]; core thread only. */
    internal var postsHeld = false
        private set
    private var postOwed = false

    /** Runs [block] with the model's posts held back and sends one at the end, if any was due (core thread). */
    private fun <T> postOnce(block: () -> T): T {
        postsHeld = true
        try {
            return block()
        } finally {
            postsHeld = false
            if (postOwed) {
                postOwed = false
                provideDataToActivity()
            }
        }
    }

    /** True = [postOnce] sends the post later. */
    internal fun holdsPost(): Boolean {
        if (postsHeld) postOwed = true
        return postsHeld
    }

    /** The wait after the last hand-made change before it is uploaded: a burst of edits is one upload. */
    internal var cloudSaveDelayMs = 60_000L

    private var cloudSaveSoon: Job? = null

    /**
     * An entry made by hand: the backup is behind, and follows once no other
     * change came for [cloudSaveDelayMs]. A process that ends before leaves
     * it waiting, and the next start uploads it. Core thread.
     */
    internal fun backUpSoon() {
        if (LocalData.keeps) StartupPrefs.lastEditMs = nowMs()
        if (!cloudSignedIn()) return
        CloudBackup.changedHere()
        val origin = JobOrigin.now()
        cloudSaveSoon?.cancel()
        val wait = scope.launch { delay(cloudSaveDelayMs) }
        cloudSaveSoon = wait
        scope.launch {
            // Only the wait is cancelled by the next change, never an upload that runs.
            wait.join()
            // A wipe in between emptied the model, and the cloud backup is not part of it.
            if (wait.isCancelled || origin.wiped) return@launch
            // A user without any import has no live model until the entry's own save is loaded.
            ensureLiveCore()
            // The user's own edit: with the last entry deleted the backup is to be empty as well.
            if (cloudSaveDue()) uploadAfter(landed = true, emptiedByUser = true)
        }
    }

    /** The backup waits for this device's model, and the model is live. */
    private fun cloudSaveDue() = CloudBackup.state == CloudBackup.State.WAITING && cloudSignedIn() && isRunning

    /** An upload that found no connection earlier, after the start put the model back. */
    fun dispatchWaitingCloudSave() {
        scope.launch {
            if (!cloudSaveDue()) return@launch
            uploadAfter(landed = true, emptiedByUser = ImportPrefs.hasModelFilesRecord && ImportPrefs.modelFiles.isEmpty())
        }
    }

    /** The user's answer to [CloudBackup.question]: this device's model replaces the backup. */
    fun dispatchReplaceCloud() {
        scope.launch { uploadAfter(landed = true, emptiedByUser = true, replace = true) }
    }

    /** The other answer: the backup becomes the base and this device's files are added to it. */
    fun dispatchLoadCloudAndAdd(mode: Int) {
        launchCloudLoad { onArrived ->
            val sync = cloudSync ?: return@launchCloudLoad false
            val files = CloudBackup.filesToAdd(ImportPrefs.modelFiles) { typeOfFile(it) } ?: return@launchCloudLoad false
            if (!sync.load(this@CoreService, onArrived)) return@launchCloudLoad false
            val landed = files.filterNot { it in ImportPrefs.modelFiles }.map { handleFileImport(it, mode) }
            if (landed.any { it }) uploadAfter(landed = true, emptiedByUser = false)
            true
        }
    }

    fun dispatchLoadFromCloud() {
        launchCloudLoad { onArrived -> cloudSync?.load(this@CoreService, onArrived) ?: false }
    }

    fun dispatchSaveToCloud(emptiedByUser: Boolean) {
        scope.launch { uploadAfter(landed = true, emptiedByUser) }
    }

    /** The cloud copy follows a change of the model, in the job that made it (core thread). */
    private suspend fun uploadAfter(landed: Boolean, emptiedByUser: Boolean, replace: Boolean = false) {
        val sync = cloudSync ?: return
        val changes = CloudBackup.changes
        val hasRows = getModes() > 0
        val hasSheet = hasRows || OwnExportSheet.userEntries(csvExport().orEmpty()).isNotEmpty()
        if (CloudSaveRule.mayUpload(landed, hasRows, hasSheet, emptiedByUser)) {
            val result = sync.save(this, replace)
            CloudBackup.saved(result, canAdd = CloudBackup.filesToAdd(ImportPrefs.modelFiles) { typeOfFile(it) } != null, changes)
        } else {
            FileLog.w(TAG, "No cloud save: ${if (landed) "the model is empty" else "the import did not land"}.")
        }
    }

    /**
     * A live core for a manual entry outside an import - a cold start
     * without fast start, or a user with no import at all: the stored
     * state is loaded (its sheet holds the entries), else an empty core is
     * installed for the first entry to build on. Core thread.
     */
    internal fun ensureLiveCore() {
        if (isRunning) return
        // Before the look at the save: it can still wait aside. Without a live core nothing is read or stored.
        if (!FullCopy.finishInterrupted()) return
        if (Path(savePath, "state").exists()) {
            if (init(logFilePath, savePath)) {
                isRunning = true
                checkAndSetModes()
                // The screens open before this load (a tab restored after
                // process death never runs the overview's price pass): post
                // the loaded model, or they keep their empty state. A save
                // of the user's entries alone has no model to post.
                if (getModes() == 0) return
                provideDataToActivity()
                resumeNativeFx()
            } else {
                rebuildDamagedSave()
            }
        } else {
            init(logFilePath, "")
        }
    }

    /** The core saves an entry itself once it knows the save directory; before any import it has none. */
    internal fun storeFirstEntry() {
        if (!Path(savePath, "state").exists() && !save(savePath)) FileLog.w(TAG, "Saving the first entry failed.")
    }

    /** After a manual entry changed the ledger: modes, store, post (core thread). */
    internal fun afterManualChange() {
        // The first entry of a manual-only user makes the ledger live.
        if (getModes() > 0) isRunning = true
        checkAndSetModes()
        if (!save(savePath)) FileLog.w(TAG, "Saving the C++ state after a manual entry failed.")
        backUpSoon()
        provideDataToActivity()
    }

    fun checkAndSetModes() {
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
        codec.currencies() ?: emptyList()

    /**
     * Pushes prices into the core in [currencies] order (the setPrice
     * contract: same order as the held list). Runs on the cpp-core
     * thread (the JNI rule).
     */
    internal fun pushPricesToCore(currencies: List<String>, prices: Map<String, Double>) {
        setPrice(Array<Double>(currencies.size) { index -> prices[currencies[index]] ?: 0.0 })
    }

    fun init(logFilePath: String, savePath: String): Boolean {
        // Every load of the save comes through here, whichever job is the first of its process.
        tellCoreToKeep()
        // A save that is not whole loads without an error and shows wrong figures.
        val loads = savePath.isNotEmpty() && !isRunning
        if (loads && !FullCopy.finishInterrupted()) return false
        // Before the load: the next save is written in this build's format.
        if (loads) SaveHistory.beforeLoad()
        return codec.init(logFilePath, savePath).also { if (loads) SaveHistory.afterLoad(it, if (it) getModes() else 0) }
    }

    /** The core writes its saves and its log only while the user keeps data here. */
    internal fun tellCoreToKeep() {
        codec.query(if (LocalData.keeps) "KEEP;1" else "KEEP;0")
    }

    /** The core parse mode [lines] (header + first data row) ask for; -1 = undecided. */
    fun detectMode(lines: Array<String>): Int = codec.detectMode(lines.asList())
    fun getFailedLines(): Int = codec.failedLines()
    fun wasLastParseBudgetCut(): Boolean = codec.wasLastParseBudgetCut()
    fun getLastParseUnprocessedRows(): Int = codec.lastParseUnprocessedRows()

    fun initWithData(data: Array<String>, mode: Int, logFilePath: String, parseBudgetMs: Long): Boolean {
        tellCoreToKeep()
        return codec.initWithData(data.asList(), mode, logFilePath, parseBudgetMs)
    }

    fun appendWithData(data: Array<String>, mode: Int, logFilePath: String, parseBudgetMs: Long): Boolean =
        codec.appendWithData(data.asList(), mode, logFilePath, parseBudgetMs)

    fun getDuplicateSkips(): Long = codec.duplicateSkips()

    /** True without a write while the user keeps no data here. */
    fun save(savePath: String): Boolean = !LocalData.keeps || !FullCopy.waits && codec.save(savePath)
    fun load(savePath: String) = codec.load(savePath)

    fun getModes(): Int = codec.modes()

    fun setWalletData(walletData: Array<String>) = codec.setWalletData(walletData.asList())
    fun setTransactionData(transactionData: Array<String>) = codec.setTransactionData(transactionData.asList())
    fun setCardWalletData(cardWalletData: Array<String>) = codec.setCardWalletData(cardWalletData.asList())
    fun setCardTransactionData(cardTransactionData: Array<String>) =
        codec.setCardTransactionData(cardTransactionData.asList())
    fun clearAll() = codec.clearAll()

    fun calculateWalletBalances() = codec.calculateBalances()

    fun getCurrencies(): Array<String>? = codec.currencies()?.toTypedArray()

    fun setPrice(prices: Array<Double>) = codec.setPrice(prices.asList())

    fun getTotalMoneySpent(): Double = codec.totalMoneySpent()
    fun getValueOfAssets(): Double = codec.totalValueOfAssets()
    fun getTotalBonus(): Double = codec.totalBonus()

    fun getTransactionsAsString(): Array<String>? = codec.transactions()?.toTypedArray()
    fun getWalletsAsString(): Array<String>? = codec.wallets()?.toTypedArray()

    fun getCardTransactionsAsStrings(): Array<String>? = codec.cardTransactions()?.toTypedArray()
    fun getCardWalletsAsStrings(): Array<String>? = codec.cardWallets()?.toTypedArray()

    fun getValueOfAssetsByWID(walletID: Int): Double = codec.walletValue(walletID)
    fun getTotalBonusByWID(walletID: Int): Double = codec.walletBonus(walletID)
    fun getMoneySpentByWID(walletId: Int): Double = codec.walletSpent(walletId)

    companion object {

        private const val TAG = "CoreService"

        // Hard wall-clock budget for one full parse in the C++ core: comfortably
        // above a real parse (the 2444-line BlockPit export takes well under a
        // second) and far below the 5-minute UI watchdog.
        internal const val PARSE_BUDGET_MS = 120_000L

        /** Every core call: the codec over the native library's one verb entry (a test scripts its own). */
        @Volatile internal var codec = CoreCodec(coreNative) { FileLog.e(TAG, it) }

        fun getDailySeries(): Array<String>? = codec.dailySeries()?.toTypedArray()

        fun getDailyWalletSeries(): Array<String>? = codec.dailyWalletSeries()?.toTypedArray()

        /** Coin movements booked without a cost: "CURRENCY;YYYY-MM-DD;qty" per wallet and day. */
        fun getUncostedLegs(): Array<String>? = codec.uncostedLegs()?.toTypedArray()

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
            withContext(CoreThread.dispatcher) {
                if (!isRunning) return@withContext emptyList()
                codec.subDailySpentSeries(windowSeconds, fromEpoch) ?: emptyList()
            }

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
            withContext(CoreThread.dispatcher) {
                if (!isRunning) return@withContext emptyList()
                codec.subDailyWalletSeries(windowSeconds, fromEpoch) ?: emptyList()
            }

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
            if (isCoreInitialized) codec.staticPrice(symbol) else 0.0

        /** Which export a history file is (its header, else the user's pick); null = unknown. */
        fun fileType(fileName: String): AppType? = onCoreThread { instance.typeOfFile(fileName) }

        /**
         * A computed read view of the core ("SPEND;2026-11", "RECURRING",
         * see the core's DataHolder::query) - the stored core is loaded
         * first when not live, so the spending screen works after a cold
         * start too. Empty when nothing is available.
         */
        fun query(q: String): List<String> = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread emptyList()
            instance.ensureLiveCore()
            codec.query(q) ?: emptyList()
        }

        /**
         * The core log's level for this process (2 = VERBOSE .. 6 = ERROR,
         * the default 3); [level] null only reads it. null = no core.
         */
        fun coreLogLevel(level: Int? = null): Int? = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread null
            codec.query(if (level == null) "LOGLEVEL" else "LOGLEVEL;$level")?.firstOrNull()?.toIntOrNull()
        }

        /**
         * Hands the EUR histories of non-EUR native currencies to the core
         * ("CUR;YYYY-MM-DD;eurPerUnit", the whole table): the next CDC
         * parse books those exports in EUR. Needs no live core.
         */
        internal fun setFxRates(lines: List<String>): Int = onCoreThread {
            if (!isCoreInitialized) return@onCoreThread 0
            codec.query("FXSET;" + lines.joinToString("|"))?.firstOrNull()?.toIntOrNull() ?: 0
        }

        /** Native currency → CDC rows the live model still holds unconverted (no rate). */
        internal fun fxNeeds(): Map<String, Int> = onCoreThread {
            if (!isCoreInitialized || !isRunning) return@onCoreThread emptyMap()
            codec.query("FXNEEDS")?.mapNotNull { line ->
                val parts = line.split(';')
                parts.getOrNull(1)?.toIntOrNull()?.let { parts[0] to it }
            }?.toMap() ?: emptyMap()
        }

        /** The per-wallet daily series of the live core (empty without one); joins the cpp-core thread. */
        fun walletSeries(): List<String> = onCoreThread {
            if (isRunning) codec.dailyWalletSeries() ?: emptyList() else emptyList()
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
            codec.exportCsv()
        }

        /** Re-posts the live state after a sheet entry the post reads changed (a bank balance). */
        fun repost() = onCoreThread {
            if (isRunning) instance.provideDataToActivity()
        }

        /** Re-posts the live state so the pre-formatted amounts follow a new display currency. */
        fun repostForDisplay() = onCoreThread {
            if (isRunning) instance.provideDataToActivity()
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
            val result = codec.computeReturns(series.joinToString("\n")) ?: ""
            if (result.isEmpty()) emptyList() else result.split("\n")
        }

        /**
         * The wipe's core step: the user's sheet and the import state reset,
         * the emptied state re-posted. false = no live core to clear.
         */
        internal fun clearCoreState(): Boolean = onCoreThread {
                // Here, not when the wipe was asked for: whatever is queued
                // by now, also by a start that still ran, is from before it.
                WipeEpoch.bumpData()
                // The user's sheet (liabilities, goals, alerts,
                // manual rows, ...) lives beside the import
                // state, which clearAll keeps it through: it
                // is emptied on its own, also without an import.
                if (isCoreInitialized) codec.sheetClear()
                RowKeys.posted.forget()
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
                    forgetLastParse()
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

        /** What the last parse said of its file: nothing of it holds for an emptied model. */
        internal fun forgetLastParse() {
            lastFailedLines = 0
            lastParseBudgetCut = false
            lastParseUnprocessedRows = 0
            lastDuplicateSkips = 0L
            CoreFx.publish(emptyMap())
        }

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

        /** Runs [block] on the core thread and waits for it, see [CoreThread.run]. */
        fun <T> onCoreThread(block: () -> T): T = CoreThread.run(block = block)

        /** Queues [block] on the core thread without waiting for it. */
        internal fun submitToCore(block: () -> Unit) = CoreThread.submit(block)

        /** A background import parses the whole model: given up after 30 s it would run on and be queued a second time. */
        private val IMPORT_TIMEOUT = 9.minutes

        @Volatile var isCoreInitialized = false

        /** The process-wide core host (created on first use, never torn down). */
        internal val instance: CoreService by lazy { CoreService() }

        /** The price-cache generation the last core post was priced with. */
        @Volatile internal var postedPriceGeneration = -1L

        /** The stock quote generation the last core post was priced with (-1 = nothing posted yet). */
        @Volatile internal var postedQuotesGeneration = -1L

        @Volatile var isInitialized = false

        @Volatile var isRunning = false

        @Volatile var hasCardTx = false
        @Volatile var hasCryptoTx = false

        val parsedDataFeed = CoreFeed<ParseData>()

        internal val imports = ImportCount()

        /** The number the next queued import gets: its posts come once [startedImports] reached it. */
        val nextImport: Long get() = imports.next

        val startedImports: Long get() = imports.started
        val chartSeriesFeed = CoreFeed<ChartSeries>()
        val walletsFeed = CoreFeed<ArrayList<Wallet>>()
        val outsideWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        val cardWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        val allWalletsFeed = CoreFeed<ArrayList<Wallet>>()
        val walletNames = CoreFeed<Array<String?>>()
        val transactionsFeed = CoreFeed<ArrayList<Transaction>>()
        val cardTransactionsFeed = CoreFeed<ArrayList<Transaction>>()
        val assetMaps = CoreFeed<ArrayList<AssetEntry>>()
        val errorCounter = CoreFeed<Int>()

        /** The newest refused import and the [errorCounter] value it was reported as. */
        @Volatile private var lastProblem: Pair<Int, ImportProblem>? = null

        /** What the error reported as [count] was, when the screen can say more than "it failed". */
        fun importProblemAt(count: Int): ImportProblem? = lastProblem?.takeIf { it.first == count }?.second

        /** Reports a refused import with its [problem]. */
        internal fun importFailed(problem: ImportProblem) {
            val count = (errorCounter.value ?: 0) + 1
            lastProblem = count to problem
            errorCounter.post(count)
        }

        val priceProvider: AssetValue = AssetValue.getInstance()

        val path: String
            get() = AppDirs.filesDir.toString()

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
            if (coreNative.load()) {
                isCoreInitialized = true
                isInitialized = true
                FileLog.d(TAG, "Core library loaded.")
            }
        }

        /**
         * Fast start: load the persisted core state, post it, then re-parse
         * the newest imported CSV in the background (see handleStartService).
         */
        fun fastStart() {
            FileLog.i(TAG, "Core dispatch: fast start")
            instance.dispatchFastStart()
            instance.dispatchWaitingCloudSave()
        }

        /** Uploads the model when an earlier change is not in the cloud copy yet. */
        fun uploadWaiting() = instance.dispatchWaitingCloudSave()

        /** Loads and posts the saved model when no core is live (no CSV re-parse). */
        fun loadSavedModel() {
            FileLog.i(TAG, "Core dispatch: saved model")
            instance.dispatchSavedModel()
            instance.dispatchWaitingCloudSave()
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
         * stay - see [handleFileImport]); [mode] = the fallback type,
         * [toCloud] = the cloud copy follows once the import landed.
         */
        fun importFile(fileName: String, mode: Int, toCloud: Boolean = false) {
            FileLog.i(TAG, "Core dispatch: file import $fileName")
            instance.dispatchFileImport(fileName, mode, toCloud)
        }

        /** Imports files the user picked, as one import (see [dispatchPicked]). */
        internal fun importPicked(fileNames: List<String>, mode: Int, toCloud: Boolean, pickedType: AppType? = null) {
            FileLog.i(TAG, "Core dispatch: ${fileNames.size} picked file(s)")
            instance.dispatchPicked(fileNames, mode, toCloud, pickedType)
        }

        /** Takes [removed] out of the model (see [dispatchRemoveFiles]). */
        internal fun removeFiles(removed: Set<String>, mode: Int, toCloud: Boolean, onRebuild: () -> Unit) =
            instance.dispatchRemoveFiles(removed, mode, toCloud, onRebuild)

        /**
         * [importFile], waiting for it (a background sync: the process may end
         * right after). [origin] = when the work that wrote the file began: a
         * wipe since then drops the import, and so does [wanted], asked when its turn comes.
         */
        fun importFileBlocking(fileName: String, mode: Int, origin: JobOrigin = JobOrigin.now(), wanted: () -> Boolean = { true }): Boolean {
            return CoreThread.run(IMPORT_TIMEOUT) {
                if (origin.wiped || !wanted()) return@run false
                FileLog.i(TAG, "Core dispatch: file import $fileName (sync)")
                instance.handleFileImport(fileName, mode)
            }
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
            forgetLastParse()
            if (!instance.save(savePath)) FileLog.w(TAG, "Saving the cleared C++ state failed.")
            instance.provideDataToActivity()
            homeWidgets?.modelEmptied()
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
        fun importCombined(fileNames: List<String>, mode: Int, toCloud: Boolean = false) {
            check(fileNames.size >= 2) {
                "importCombined needs at least 2 file names"
            }
            FileLog.i(TAG, "Core dispatch: combined import of ${fileNames.size} files")
            instance.dispatchCombined(fileNames, mode, toCloud)
        }

        fun replaceCloud() {
            FileLog.i(TAG, "Core dispatch: cloud save over a backup from elsewhere")
            instance.dispatchReplaceCloud()
        }

        fun loadCloudAndAdd(mode: Int) {
            FileLog.i(TAG, "Core dispatch: cloud load, then this device's files")
            instance.dispatchLoadCloudAndAdd(mode)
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

        /**
         * Saves the current model to the signed-in user's encrypted cloud
         * document; [emptiedByUser] = also a model with nothing left in it.
         */
        fun saveToCloud(emptiedByUser: Boolean = false) {
            if (isCoreInitialized) {
                FileLog.i(TAG, "Core dispatch: cloud save")
                instance.dispatchSaveToCloud(emptiedByUser)
                return
            }
            // The C++ core is the only save source: without the native
            // library there is nothing to save - the guarded refusal.
            FileLog.e(TAG, "Saving to Firebase needs the C++ core, which is unavailable.")
            errorCounter.post((errorCounter.value ?: 0) + 1)
        }

    }
}
