package at.msd.friehs_bicha.cdcsvparser.core

import androidx.lifecycle.MutableLiveData
import at.msd.friehs_bicha.cdcsvparser.transactions.CroCardTransaction
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet

/**
 * Read surface of the process-wide transaction core.
 * Consumers (fragments, view-models, screens, utilities) hold a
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

    val errorCounter: MutableLiveData<Int>
    val parsedDataLiveData: MutableLiveData<ParseData>
    val chartSeriesLiveData: MutableLiveData<ChartSeries>
    val transactionsLiveData: MutableLiveData<ArrayList<Transaction>>
    val cardTransactionsLiveData: MutableLiveData<ArrayList<CroCardTransaction>>
    val walletsLiveData: MutableLiveData<ArrayList<Wallet>>
    val allWalletsLiveData: MutableLiveData<ArrayList<Wallet>>

    /** The C++ core's own log file (settings screen target). */
    val logFilePath: String

    /** Runs [block] on the single `"cpp-core"` thread and returns its value. */
    fun <T> onCoreThread(block: () -> T): T

    /** Sub-daily EUR flow (spent chart frames; sparse slot lines). */
    suspend fun subDailySpentSeries(windowSeconds: Int, fromEpoch: Long): List<String>

    /** Sub-daily per-wallet balances (stock chart frames). */
    suspend fun subDailyWalletSeries(windowSeconds: Int, fromEpoch: Long): List<String>

    /** One wallet's typed asset state (standard layout). */
    fun getAssetMap(walletId: Int): WalletAssets

    /** Imports one CSV (a private-storage file name, or raw lines). */
    fun importData(data: ArrayList<String>?, mode: Int, fileName: String? = null)

    /**
     * Dispatches a COMBINED multi-file import (union view) for the given
     * history file names; needs at least 2, runs on the cpp-core thread.
     */
    fun importCombined(fileNames: List<String>, mode: Int)

    fun fastStart()
    fun loadFromCloud()
    fun saveToCloud()
    fun refreshPricesIfStale()
}

/**
 * Default [CoreSource]: a thin forwarder onto [CoreService] — the single
 * process-wide core holder. Every read goes through [CoreService] again,
 * so behavior (lazy companion init, .so load, thread discipline) is
 * byte-identical to the old direct reads.
 */
object Core : CoreSource {
    override val isCoreInitialized: Boolean
        get() = CoreService.isCoreInitialized

    override val lastFailedLines: Int
        get() = CoreService.lastFailedLines

    override val lastDuplicateSkips: Long
        get() = CoreService.lastDuplicateSkips

    override val errorCounter: MutableLiveData<Int>
        get() = CoreService.errorCounter

    override val parsedDataLiveData: MutableLiveData<ParseData>
        get() = CoreService.parsedDataLiveData

    override val chartSeriesLiveData: MutableLiveData<ChartSeries>
        get() = CoreService.chartSeriesLiveData

    override val transactionsLiveData: MutableLiveData<ArrayList<Transaction>>
        get() = CoreService.transactionsLiveData

    override val cardTransactionsLiveData: MutableLiveData<ArrayList<CroCardTransaction>>
        get() = CoreService.cardTransactionsLiveData

    override val walletsLiveData: MutableLiveData<ArrayList<Wallet>>
        get() = CoreService.walletsLiveData

    override val allWalletsLiveData: MutableLiveData<ArrayList<Wallet>>
        get() = CoreService.allWalletsLiveData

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

    override fun getAssetMap(walletId: Int): WalletAssets =
        CoreService.getAssetMap(walletId)

    override fun importData(
        data: ArrayList<String>?,
        mode: Int,
        fileName: String?,
    ) = CoreService.importData(data, mode, fileName)

    override fun importCombined(fileNames: List<String>, mode: Int) =
        CoreService.importCombined(fileNames.toList(), mode)

    override fun fastStart() = CoreService.fastStart()

    override fun loadFromCloud() = CoreService.loadFromCloud()

    override fun saveToCloud() = CoreService.saveToCloud()

    override fun refreshPricesIfStale() = CoreService.refreshPricesIfStale()
}
