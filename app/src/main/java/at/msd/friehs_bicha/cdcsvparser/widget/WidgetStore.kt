package at.msd.friehs_bicha.cdcsvparser.widget

import at.msd.friehs_bicha.cdcsvparser.core.netWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.parseWalletSeries
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import android.content.Context
import androidx.glance.appwidget.updateAll
import at.msd.friehs_bicha.cdcsvparser.app.DeltaBasis
import at.msd.friehs_bicha.cdcsvparser.app.SummaryDelta
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.price.SeriesCacheFile
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.toKotlinLocalDate
import java.io.File
import java.time.LocalDate
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath

/**
 * The widget's snapshot file and its writers. Two paths write it: the
 * Overview hero (from the figures it just showed) and the background
 * price pass ([fromCore], same inputs read from the persisted state), so
 * the widget repeats the number the app shows.
 */
object WidgetStore {
    private const val TAG = "WidgetStore"

    /** The same figures are rewritten (new time) at most this often. */
    private const val REWRITE_MS = 15 * 60_000L

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var last: WidgetSnapshot? = null

    private val _version = MutableStateFlow(0L)

    /** Bumped on every change a drawn widget must reload for (figures, wipe, privacy). */
    val version: StateFlow<Long> = _version

    private fun file(context: Context) = File(context.filesDir, WidgetSnapshot.FILE_NAME)

    /** The stored snapshot; null = none yet or wiped (the empty state). */
    fun read(context: Context): WidgetSnapshot? =
        file(context).takeIf { it.exists() }?.let { f ->
            runCatching { f.readText() }.getOrNull()?.let(WidgetSnapshot::decode)
        }

    /** Writes [snapshot] and redraws the placed widgets. */
    suspend fun write(context: Context, snapshot: WidgetSnapshot) {
        mutex.withLock {
            if (!LocalData.keeps) return
            val prev = last ?: read(context)
            if (prev != null && snapshot.sameFigures(prev) && snapshot.writtenAtMs - prev.writtenAtMs < REWRITE_MS) return
            try {
                file(context).writeAtomic(WidgetSnapshot.encode(snapshot))
            } catch (e: IOException) {
                FileLog.w(TAG, "Widget snapshot not written: $e")
                return
            }
            last = snapshot
        }
        redraw(context)
    }

    /** Deletes the snapshot (delete all data): the widget falls back to its empty state. True when none is left. */
    suspend fun clear(context: Context): Boolean {
        val gone = mutex.withLock {
            last = null
            file(context).let { it.delete() || !it.exists() }
        }
        redraw(context)
        return gone
    }

    /** Drops the figures and reads what is left (manual entries) off the caller's thread. */
    fun resetSoon(context: Context) {
        val app = context.applicationContext
        scope.launch {
            clear(app)
            runCatching { fromCore(app) }.onFailure { FileLog.w(TAG, "Widget not refreshed: $it") }
        }
    }

    /** Redraws the placed widgets (a privacy toggle needs no new figures). */
    suspend fun redraw(context: Context) {
        _version.update { it + 1 }
        runCatching { NetWorthWidget().updateAll(context.applicationContext) }
            .onFailure { FileLog.w(TAG, "Widget redraw failed: $it") }
    }

    /** The hero's figures, written off the caller's thread. */
    fun writeFromHero(context: Context, summary: SummaryDelta, spark: List<Double>) {
        val app = context.applicationContext
        val display = DisplayCurrency.state.value
        val snapshot = WidgetSnapshot.of(summary, spark, System.currentTimeMillis(), display.code, display.perEur)
        scope.launch { write(app, snapshot) }
    }

    /**
     * The background pass's write: the hero's inputs read from the live
     * core and the on-disk price caches (no network). Call off the
     * cpp-core thread, after a pass that produced fresh prices. No wallet
     * series or no snapshot line = nothing written (the old figures stay,
     * with their time).
     */
    suspend fun fromCore(context: Context) {
        val wallet = CoreService.walletSeries()
        val currencies = parseWalletSeries(wallet).keys.toList()
        if (currencies.isEmpty()) return
        val sheet = CoreService.netWorthSnapshot()
        DisplayRates.applySaved()
        val history = cachedHistory(context, currencies)
        val live = HeldPrices.fromCache(currencies)
        val basis = if (UiPrefs.deltaBasis30d) DeltaBasis.THIRTY_DAYS else DeltaBasis.DAY
        val today = LocalDate.now().toKotlinLocalDate()
        val summary = SummaryDelta.deltaChipSnapshot(wallet, history, live, today, basis, sheet) ?: return
        val spark = SummaryDelta.dailyValues(wallet, history, live, today, WidgetSnapshot.SPARK_DAYS)
        val display = DisplayCurrency.state.value
        write(context, WidgetSnapshot.of(summary, spark, System.currentTimeMillis(), display.code, display.perEur))
    }

    /**
     * The daily closes the history pass left on disk: coins from its cache,
     * securities from the stock quotes, foreign fiat cash from the FX table.
     */
    private fun cachedHistory(context: Context, currencies: List<String>): Map<String, List<Pair<Long, Double>>> {
        val coins = runCatching {
            SeriesCacheFile.read(File(context.filesDir, PriceHistoryProvider.CACHE_FILE_NAME).toKotlinxPath(), "d")
        }.getOrDefault(emptyMap())
        val out = HashMap<String, List<Pair<Long, Double>>>()
        for (cur in currencies) coins[cur]?.let { out[cur] = it.points }
        if (currencies.any(Securities::isIsin)) {
            StockPriceStore.quotedHistory().forEach { (isin, points) -> if (isin in currencies) out[isin] = points }
        }
        for (cur in currencies) FiatCash.dailyEur(cur)?.let { out[cur] = it }
        return out
    }
}
