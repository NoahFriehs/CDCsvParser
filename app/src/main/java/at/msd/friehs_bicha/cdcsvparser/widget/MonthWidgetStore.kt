package at.msd.friehs_bicha.cdcsvparser.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import java.io.File
import java.io.IOException
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.toJavaYearMonth

/**
 * The "this month" widget's snapshot file and its writer: the current
 * month's spending, budgets and saving read from the core after every
 * model post and on every background pass (the month rolls over without
 * a post).
 */
object MonthWidgetStore {
    private const val TAG = "MonthWidgetStore"

    /** Posts come in bursts (fast start, then the price pass): one read after they settle. */
    private const val SETTLE_MS = 2_000L

    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null

    private val _version = MutableStateFlow(0L)

    /** Bumped on every change a drawn widget must reload for (figures, wipe, privacy). */
    val version: StateFlow<Long> = _version

    private fun file(context: Context) = File(context.filesDir, MonthSnapshot.FILE_NAME)

    /** The stored snapshot; null = none yet or wiped (the empty state). */
    fun read(context: Context): MonthSnapshot? =
        file(context).takeIf { it.exists() }?.let { f ->
            runCatching { f.readText() }.getOrNull()?.let(MonthSnapshot::decode)
        }

    /** A model post: re-reads the month once the burst settles, off the caller's thread. */
    fun refreshSoon(context: Context) {
        val app = context.applicationContext
        pending?.cancel()
        pending = scope.launch {
            delay(SETTLE_MS)
            // The next post cancels the wait only: a read it cut between file and redraw
            // would leave the old picture, and the next read finds nothing new to write.
            withContext(NonCancellable) {
                runCatching { fromCore(app) }.onFailure { FileLog.w(TAG, "Month widget not refreshed: $it") }
            }
        }
    }

    /** Drops the figures and reads what is left (manual entries) off the caller's thread. */
    fun resetSoon(context: Context) {
        val app = context.applicationContext
        scope.launch {
            clear(app)
            refreshSoon(app)
        }
    }

    /**
     * Reads the current month from the core (joins the cpp-core thread:
     * never call on Main) and writes it when the figures changed.
     */
    suspend fun fromCore(context: Context) {
        if (!CoreService.isCoreInitialized) return
        val month = YearMonth.now()
        val categories = CoreService.query("SPEND;$month").mapNotNull { SpendingLines.parseCategory(it) }
        val budgets = CoreService.query("BUDGETS;$month").mapNotNull { SpendingLines.parseBudget(it) }
        val flows = FlowLines.parse(CoreService.query("FLOWS")).months.firstOrNull { it.month.toJavaYearMonth() == month }
        // No model (none yet, wiped, or its save did not load): 0 spent would be a made-up figure.
        if (categories.isEmpty() && budgets.isEmpty() && flows == null && CoreService.query("MONTHS").isEmpty()) return
        val display = DisplayCurrency.state.value
        val snapshot = MonthSnapshot.of(
            month, categories, budgets, flows, System.currentTimeMillis(), display.code, display.perEur,
        )
        mutex.withLock {
            if (!LocalData.keeps || !snapshot.needsWrite(read(context))) return
            try {
                file(context).writeAtomic(MonthSnapshot.encode(snapshot))
            } catch (e: IOException) {
                FileLog.w(TAG, "Month widget snapshot not written: $e")
                return
            }
        }
        redraw(context)
    }

    /** Deletes the snapshot (delete all data): the widget falls back to its empty state. True when none is left. */
    suspend fun clear(context: Context): Boolean {
        pending?.cancel()
        val gone = mutex.withLock { file(context).let { it.delete() || !it.exists() } }
        redraw(context)
        return gone
    }

    /** Redraws the placed widgets (a privacy toggle needs no new figures). */
    suspend fun redraw(context: Context) {
        _version.update { it + 1 }
        runCatching { MonthWidget().updateAll(context.applicationContext) }
            .onFailure { FileLog.w(TAG, "Month widget redraw failed: $it") }
    }
}
