package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.FileUtil
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.io.files.Path
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * What the keyed CryptoCompare deep source has spent and already learned,
 * shared by every pass and kept on disk: the key's budget is per MONTH, and
 * the history pass builds a new source per pass, so neither the call count
 * nor "CC has nothing more for this coin" may live in the source.
 *
 * - The month's call count, capped by the source.
 * - Unknown coins (HTTP 404: stock tickers, exchange fee tokens): not asked
 *   again for [MARKER_TTL_DAYS].
 * - Served windows: the days CC already answered for a coin (back to its
 *   listing day when the reply ended there). A coin whose cache starts after
 *   the wanted window is asked from the window start every pass; CC's answer
 *   would be the same, so it is not bought again for [MARKER_TTL_DAYS]. The
 *   same holds when CC has more than a call's pages reach (capped).
 *
 * A served window is written down only once the bought days are on disk
 * themselves ([settle]): a pass that dies or is wiped before its save would
 * otherwise leave a marker for days nobody has.
 *
 * Deleting the price caches deletes the file; the [WipeEpoch] bump makes this
 * instance forget the markers too (the month's call count stays - those calls
 * were spent).
 */
class CcDeepLedger(
    private val file: () -> Path? = { null },
    private val todayUtcDay: () -> Long = PriceHistoryProvider::todayUtcDay,
) {
    @Serializable
    private data class Served(val from: Long, val to: Long, val day: Long, val capped: Boolean = false)

    @Serializable
    private data class State(
        val month: String = "",
        val calls: Int = 0,
        val unknown: Map<String, Long> = emptyMap(),
        val served: Map<String, Served> = emptyMap(),
    )

    private val lock = SynchronizedObject()
    private var state = State()
    private var loadedEpoch: Long? = null

    /** Bought in this pass, not known to be on disk yet. */
    private val pending = HashMap<String, Served>()

    fun callsThisMonth(): Int = synchronized(lock) { current().let { if (it.month == month()) it.calls else 0 } }

    fun countCall() = synchronized(lock) {
        val s = current()
        val month = month()
        update(s.copy(month = month, calls = if (s.month == month) s.calls + 1 else 1))
    }

    fun isUnknown(symbol: String): Boolean = synchronized(lock) { current().unknown[symbol]?.let(::fresh) == true }

    fun markUnknown(symbol: String) = synchronized(lock) {
        val s = current()
        update(s.copy(unknown = s.unknown + (symbol to todayUtcDay())))
    }

    /** True when CC already answered every day of [fromDay]..[toDay] for [symbol]. */
    fun covers(symbol: String, fromDay: Long, toDay: Long): Boolean = synchronized(lock) {
        val served = current().let { pending[symbol] ?: it.served[symbol] } ?: return false
        return fresh(served.day) && (served.capped || fromDay >= served.from) && toDay <= served.to
    }

    /** CC answered [fromDay]..[toDay] ([Long.MIN_VALUE] = back to the listing day). */
    fun markServed(symbol: String, fromDay: Long, toDay: Long) = synchronized(lock) {
        current()
        pending[symbol] = Served(fromDay, toDay, todayUtcDay())
    }

    /**
     * CC's pages for [symbol] ran out at [fromDay] with older days left: a
     * call buys at most that reach, so any older window is covered too.
     */
    fun markCapped(symbol: String, fromDay: Long, toDay: Long) = synchronized(lock) {
        current()
        pending[symbol] = Served(fromDay, toDay, todayUtcDay(), capped = true)
    }

    /** The bought series are on disk ([saved]) and count as served, or are lost and may be bought again. */
    fun settle(saved: Boolean) = synchronized(lock) {
        val s = current()
        if (saved && pending.isNotEmpty()) update(s.copy(served = s.served + pending))
        pending.clear()
    }

    /**
     * Runs [delete] (a wipe of the cache files, this one too) and writes the
     * month's call count back: the key's quota is spent whatever is deleted.
     */
    fun keepCalls(delete: () -> Unit) = synchronized(lock) {
        val spent = if (loadedEpoch != null) state else read() ?: State()
        delete()
        loadedEpoch = WipeEpoch.current()
        pending.clear()
        state = State(month = spent.month, calls = spent.calls)
        if (state.calls > 0) update(state)
    }

    private fun fresh(day: Long) = todayUtcDay() - day <= MARKER_TTL_DAYS

    private fun month(): String = LocalDate.fromEpochDays(todayUtcDay()).let { "${it.year}-${it.month.number}" }

    private fun current(): State {
        val epoch = WipeEpoch.current()
        if (loadedEpoch == epoch) return state
        val wiped = loadedEpoch != null
        loadedEpoch = epoch
        pending.clear()
        val spent = state
        state = if (wiped) State(month = spent.month, calls = spent.calls) else read() ?: State()
        return state
    }

    private fun read(): State? = try {
        file()?.takeIf { it.exists() }?.let { json.decodeFromString(State.serializer(), it.readText()) }
    } catch (e: Exception) {
        FileLog.w(TAG, "Unreadable CC ledger ($e); starting a new one.")
        null
    }

    private fun update(next: State) {
        state = next
        val target = file() ?: return
        try {
            target.writeAtomic(json.encodeToString(State.serializer(), next))
        } catch (e: Exception) {
            FileLog.w(TAG, "Failed to save the CC ledger: $e")
        }
    }

    companion object {
        const val FILE_NAME = "cc_deep_ledger.json"
        private const val TAG = "DeepCC"

        /** A coin can get listed on CC, a late listing can grow older data. */
        private const val MARKER_TTL_DAYS = 30L

        private val json = Json { ignoreUnknownKeys = true }

        val shared: CcDeepLedger by lazy {
            CcDeepLedger(file = { runCatching { Path(AppDirs.filesDir, FILE_NAME) }.getOrNull() })
        }
    }
}
