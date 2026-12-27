package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotRowsQuery
import at.msd.friehs_bicha.cdcsvparser.ui.display.parseDepotPart
import at.msd.friehs_bicha.cdcsvparser.wallet.held
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Read surface of the process-wide transaction core.
 * Consumers (view-models, screens, utilities) hold a
 * [CoreSource] — never the `CoreService.Companion` directly — so the
 * core's host (the app-scoped [CoreService] instance) can change without touching the
 * UI layer. The surface is EXACTLY the members the consumers read
 * today; nothing else leaks through.
 *
 * [lastFailedLines] / [logFilePath] are read-only here on
 * purpose: all writes stay on the core side.
 */
interface CoreSource {

    /** The native library loaded (the C++ core is usable). */
    val isCoreInitialized: Boolean

    /** Unparsable CSV lines of the last parse (0 = clean). */
    val lastFailedLines: Int

    /**
     * Duplicate rows the C++ core skipped in the last COMBINED import
     * (0 after any plain single import — a fresh TM per single import).
     */
    val lastDuplicateSkips: Long

    val errorCounter: CoreFeed<Int>

    /** What the error reported as [count] was, when known. */
    fun importProblemAt(count: Int): ImportProblem? = null

    /** The imports whose work began (see [ImportRun][at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportRun]). */
    val startedImports: Long get() = Long.MAX_VALUE

    /** The last import that ended without a post and without an error (see [ImportCount.endedWithoutPost]). */
    val endedWithoutPost: StateFlow<Long> get() = MutableStateFlow(0L)
    val parsedDataFeed: CoreFeed<ParseData>
    val chartSeriesFeed: CoreFeed<ChartSeries>
    val transactionsFeed: CoreFeed<ArrayList<Transaction>>
    val cardTransactionsFeed: CoreFeed<ArrayList<Transaction>>
    val walletsFeed: CoreFeed<ArrayList<Wallet>>
    val allWalletsFeed: CoreFeed<ArrayList<Wallet>>

    /**
     * The wallets of what the user holds. [walletsFeed] also carries the outside wallets, the other
     * side of coins moved in or out: only the Holdings page and a lookup by row or name read it raw.
     */
    val heldWallets: List<Wallet> get() = walletsFeed.value.orEmpty().held()

    /** The C++ core's own log file (settings screen target). */
    val logFilePath: String

    /** Runs [block] on the single `"cpp-core"` thread and returns its value. */
    fun <T> onCoreThread(block: () -> T): T

    /** Sub-daily EUR flow (spent chart frames; sparse slot lines). */
    suspend fun subDailySpentSeries(windowSeconds: Int, fromEpoch: Long): List<String>

    /** Sub-daily per-wallet balances (stock chart frames). */
    suspend fun subDailyWalletSeries(windowSeconds: Int, fromEpoch: Long): List<String>

    /**
     * Money spent of only the wallets of [currencies] (one chart part):
     * daily "YYYY-MM-DD;v" lines ([windowSeconds] = 0), else sub-daily slot
     * lines over the full ledger, like [subDailySpentSeries] from 0.
     */
    suspend fun spentOf(currencies: Collection<String>, windowSeconds: Int): List<String> = emptyList()

    /** What each place holds per asset (the `DEPOTS` lines). */
    suspend fun depotLines(): List<String> = emptyList()

    /** The rows of [currency] at the place [depot], with their balance and money; null = never there. */
    suspend fun depotPart(currency: String, depot: String): DepotPart? = null

    /** The salaries' level jumps of the bank data (the FLOWS `FJ` lines). */
    suspend fun salaryJumps(): List<FlowLines.Jump> = emptyList()

    /** The cash flows per month (income is known only inside the bank data's span). */
    suspend fun flowMonths(): List<FlowLines.Month> = emptyList()

    /** One wallet's typed asset state (standard layout). */
    fun getAssetMap(walletId: Int): WalletAssets

    /** Imports one CSV (a private-storage file name, or raw lines). */
    fun importData(data: ArrayList<String>?, mode: Int, fileName: String? = null)

    /**
     * Imports one history file into the model (the other part's files stay);
     * [toCloud] = the cloud copy follows once the import landed.
     */
    fun importFile(fileName: String, mode: Int, toCloud: Boolean)

    /**
     * Dispatches a COMBINED multi-file import (union view) for the given
     * history file names; needs at least 2, runs on the cpp-core thread.
     */
    fun importCombined(fileNames: List<String>, mode: Int, toCloud: Boolean)

    fun fastStart()
    fun loadSavedModel()
    fun loadFromCloud()
    /** [emptiedByUser] = the user removed the last file: the cloud copy may become empty too. */
    fun saveToCloud(emptiedByUser: Boolean = false)
    fun refreshPricesIfStale()
}

/**
 * Default [CoreSource]: a thin forwarder onto [CoreService] — the single
 * process-wide core holder. Every read goes through [CoreService] again,
 * so behavior (lazy companion init, .so load, thread discipline) is the
 * same as a direct call.
 */
object Core : CoreSource {
    override val isCoreInitialized: Boolean
        get() = CoreService.isCoreInitialized

    override val lastFailedLines: Int
        get() = CoreService.lastFailedLines

    override val lastDuplicateSkips: Long
        get() = CoreService.lastDuplicateSkips

    override val errorCounter: CoreFeed<Int>
        get() = CoreService.errorCounter

    override fun importProblemAt(count: Int): ImportProblem? = CoreService.importProblemAt(count)

    override val startedImports: Long get() = CoreService.startedImports

    override val endedWithoutPost: StateFlow<Long> get() = CoreService.imports.endedWithoutPost

    override val parsedDataFeed: CoreFeed<ParseData>
        get() = CoreService.parsedDataFeed

    override val chartSeriesFeed: CoreFeed<ChartSeries>
        get() = CoreService.chartSeriesFeed

    override val transactionsFeed: CoreFeed<ArrayList<Transaction>>
        get() = CoreService.transactionsFeed

    override val cardTransactionsFeed: CoreFeed<ArrayList<Transaction>>
        get() = CoreService.cardTransactionsFeed

    override val walletsFeed: CoreFeed<ArrayList<Wallet>>
        get() = CoreService.walletsFeed

    override val allWalletsFeed: CoreFeed<ArrayList<Wallet>>
        get() = CoreService.allWalletsFeed

    override val logFilePath: String
        get() = CoreService.logFilePath

    override fun <T> onCoreThread(block: () -> T): T =
        CoreService.onCoreThread(block)

    override suspend fun subDailySpentSeries(
        windowSeconds: Int,
        fromEpoch: Long,
    ): List<String> = CoreService.subDailySpentSeries(windowSeconds, fromEpoch)

    override suspend fun subDailyWalletSeries(
        windowSeconds: Int,
        fromEpoch: Long,
    ): List<String> = CoreService.subDailyWalletSeries(windowSeconds, fromEpoch)

    override suspend fun spentOf(currencies: Collection<String>, windowSeconds: Int): List<String> {
        val list = currencies.joinToString("|")
        val q = if (windowSeconds == 0) "SPENTBY;$list" else "SPENTBYSUB;$windowSeconds;$list"
        return withContext(Dispatchers.Default) { CoreService.query(q) }
    }

    override suspend fun depotLines(): List<String> = withContext(Dispatchers.Default) { CoreService.query("DEPOTS") }

    override suspend fun depotPart(currency: String, depot: String): DepotPart? =
        withContext(Dispatchers.Default) { parseDepotPart(currency, depot, CoreService.query(depotRowsQuery(currency, depot))) }

    override suspend fun salaryJumps(): List<FlowLines.Jump> =
        withContext(Dispatchers.Default) { FlowLines.parse(CoreService.query("FLOWS")).jumps }

    override suspend fun flowMonths(): List<FlowLines.Month> =
        withContext(Dispatchers.Default) { FlowLines.parse(CoreService.query("FLOWS")).months }

    override fun getAssetMap(walletId: Int): WalletAssets =
        CoreService.getAssetMap(walletId)

    override fun importData(
        data: ArrayList<String>?,
        mode: Int,
        fileName: String?,
    ) = CoreService.importData(data, mode, fileName)

    override fun importFile(fileName: String, mode: Int, toCloud: Boolean) =
        CoreService.importFile(fileName, mode, toCloud)

    override fun importCombined(fileNames: List<String>, mode: Int, toCloud: Boolean) =
        CoreService.importCombined(fileNames.toList(), mode, toCloud)

    override fun fastStart() = CoreService.fastStart()

    override fun loadSavedModel() = CoreService.loadSavedModel()

    override fun loadFromCloud() = CoreService.loadFromCloud()

    override fun saveToCloud(emptiedByUser: Boolean) = CoreService.saveToCloud(emptiedByUser)

    override fun refreshPricesIfStale() = CoreService.refreshPricesIfStale()
}
