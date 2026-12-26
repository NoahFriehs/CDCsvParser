package at.msd.friehs_bicha.cdcsvparser.price

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.PlatformThread
import kotlinx.datetime.LocalDate
import kotlinx.atomicfu.atomic
import at.msd.friehs_bicha.cdcsvparser.util.nowMs

/**
 * A deep daily-EUR price source (history beyond CoinGecko's public 365-day
 * window). [dailyEur] answers on the Dispatchers.IO thread during the
 * history pass and must FAIL FAST (no sleeping on a hot path, no throwing):
 *
 * @return the symbol's daily closes on UTC epoch days [fromDay]..[toDay]
 *         (ascending, one point per day — sub-daily candles reduced to the
 *         day's close), or null when this source cannot serve the symbol:
 *         unknown pair/id, rejected request (401/403/429), the series ends
 *         far before [toDay], or any network error.
 *
 * A source that meets an auth/rate wall sets [passExhausted]; the
 * [DeepHistoryChain] then skips it for the rest of the pass.
 */
interface DeepHistorySource {
    val name: String

    var passExhausted: Boolean

    /** Hook at pass start (per-process budgets reset their pass counter). */
    fun onPassStart() {}

    /** The series answered so far are in the history cache file, or ([saved] = false) will never be. */
    fun onCacheSaved(saved: Boolean) {}

    fun dailyEur(symbol: String, fromDay: Long, toDay: Long): List<Pair<Long, Double>>?
}

/**
 * The fallback chain over the deep sources. Per symbol, the first source
 * returning a USABLE series wins; nulls and failures just walk the chain on.
 * "Usable" = non-empty AND reaching within a day of [toDay] (a series ending
 * at an old delisting cannot price the present and must not win).
 * A winner that starts late gets its older days from a later source that
 * agrees with it (`stitchOlder`); every series is cut at its last level
 * shift first (`sinceLastLevelShift`). With no usable series the longest
 * one ending in the past is returned (a delisted coin's history; the caller
 * sees it ends before today).
 *
 * Chain order encodes the budget policy: free keyless sources first
 * (Bitstamp, Kraken, Binance, Crypto.com), the keyless 365-day CoinGecko live path is tried by
 * the caller when the chain comes up empty, and the budget-limited keyed
 * source (CryptoCompare, 100 calls/month) is the LAST deep source.
 *
 * A coin in [renames] gets its days before the rename from its old ticker.
 */
class DeepHistoryChain(
    private val sources: List<DeepHistorySource>,
    private val renames: Map<String, TickerRename> = TICKER_RENAMES,
    /** Whether a close is another coin's under the same ticker. */
    private val isOther: (symbol: String, close: Double) -> Boolean = CryptoPricesCryptoCompare::isOtherCoin,
) {

    private companion object {
        private const val TAG = "DeepChain"
    }

    fun beginPass() {
        sources.forEach { it.onPassStart() }
    }

    /** See [DeepHistorySource.onCacheSaved]. */
    fun cacheSaved(saved: Boolean) = sources.forEach { it.onCacheSaved(saved) }

    /** @return (series, winning source name) or null when every source declined. */
    fun fetch(symbol: String, fromDay: Long, toDay: Long): Pair<List<Pair<Long, Double>>, String>? {
        // Same ambiguous-ticker list as the live price path: these symbols
        // must stay UNPRICED everywhere (the deep sources' plain-ticker
        // lookups would pick a same-named different coin — see BOOST).
        if (CryptoPricesCryptoCompare.noLivePrice(symbol)) {
            FileLog.d(TAG, "Deep history skipped for $symbol (ambiguous ticker, see NO_LIVE_PRICE_SYMBOLS).")
            return null
        }
        val rename = renames[symbol.uppercase()]
        val current = fetchTicker(rename?.newTicker ?: symbol, fromDay, toDay)
        if (rename == null) return current
        // The old ticker fills only the days before both the rename and the
        // current ticker's first day.
        val currentStart = current?.first?.firstOrNull()?.first ?: (toDay + 1)
        val oldTo = minOf(rename.sinceDay - 1, currentStart - 1, toDay)
        if (oldTo < fromDay) return current
        val (old, oldName) = fetchOldTicker(rename.oldTicker, fromDay, oldTo) ?: return current
        FileLog.d(TAG, "Deep history for $symbol: ${old.size} days before the rename as ${rename.oldTicker} from $oldName.")
        val name = "$oldName(${rename.oldTicker})"
        return if (current == null) old to name else (old + current.first) to "${current.second}+$name"
    }

    /**
     * The first source's days of [oldTicker] in [fromDay]..[toDay]. Not cut
     * at level shifts: the window ends before the ticker was reused, and a
     * collapse inside it (Terra's in May 2022) is real.
     */
    private fun fetchOldTicker(oldTicker: String, fromDay: Long, toDay: Long): Pair<List<Pair<Long, Double>>, String>? {
        for (source in sources) {
            if (source.passExhausted) continue
            val series = source.dailyEur(oldTicker, fromDay, toDay)?.filter { it.first in fromDay..toDay }
            if (!series.isNullOrEmpty()) return series to source.name
        }
        return null
    }

    /** The first usable series of [symbol] (see the class doc). */
    private fun fetchTicker(symbol: String, fromDay: Long, toDay: Long): Pair<List<Pair<Long, Double>>, String>? {
        // A symbol held in another unit (gold in grams) is fetched as its quote.
        val quoted = PriceUnits.quotedAs(symbol) ?: symbol
        var past: Pair<List<Pair<Long, Double>>, String>? = null
        for ((i, source) in sources.withIndex()) {
            if (source.passExhausted) continue
            val series = source.dailyEur(quoted, fromDay, toDay)?.let(::sinceLastLevelShift)
            if (series.isNullOrEmpty()) continue
            // Asked by the bare ticker, an exchange may list another coin under it.
            if (quoted == symbol && isOther(symbol, series.last().second)) {
                FileLog.w(TAG, "${source.name}'s $symbol is another coin (its close is far from the reference); passed over.")
                continue
            }
            if (series.last().first >= toDay - 1) {
                val (full, name) = stitchOlder(quoted, series, source.name, sources.drop(i + 1), fromDay, toDay)
                return full.map { (day, p) -> day to PriceUnits.toHeldUnit(symbol, p) } to name
            }
            if (past == null || series.size > past.first.size) past = series to source.name
        }
        // No source trades the coin today (delisted): its past still prices
        // the tax years; the caller lays the present (CoinGecko) over it.
        return past?.let { (series, name) -> series.map { (day, p) -> day to PriceUnits.toHeldUnit(symbol, p) } to name }
    }

    /**
     * A winner that starts after [fromDay] (a coin listed late on that
     * exchange) gets its older days from the [later] sources: the first
     * one whose series meets the winner's start and agrees with it there
     * is prepended. Tax years need the days before a late listing.
     */
    private fun stitchOlder(
        symbol: String,
        winner: List<Pair<Long, Double>>,
        winnerName: String,
        later: List<DeepHistorySource>,
        fromDay: Long,
        toDay: Long,
    ): Pair<List<Pair<Long, Double>>, String> {
        val start = winner.first().first
        if (start <= fromDay) return winner to winnerName
        for (source in later) {
            if (source.passExhausted) continue
            val other = source.dailyEur(symbol, fromDay, toDay)?.let(::sinceLastLevelShift) ?: continue
            val older = olderPart(winner, other, sameCoin = symbol.uppercase() in KrakenHistorySource.EUR_PAIRS) ?: continue
            FileLog.d(TAG, "Deep history for $symbol: ${older.size} older days from ${source.name} before $winnerName.")
            return (older + winner) to "$winnerName+${source.name}"
        }
        return winner to winnerName
    }
}

/**
 * A coin that traded as [oldTicker] before [sinceDay] (UTC epoch day of the
 * rename); [newTicker] = the one it trades as now, when it is held under
 * another (null = the held one).
 */
data class TickerRename(val oldTicker: String, val sinceDay: Long, val newTicker: String? = null)

/**
 * Renamed coins whose sources answer the new ticker only from its relisting.
 * Terra Classic traded as LUNA until 2022-05-28; LUNA is Terra 2.0 after it.
 * MATIC became POL one to one (the exchanges switched in September 2024).
 */
internal val TICKER_RENAMES: Map<String, TickerRename> = mapOf(
    "LUNC" to TickerRename("LUNA", LocalDate(2022, 5, 28).toEpochDays()),
    "MATIC" to TickerRename("MATIC", LocalDate(2024, 9, 13).toEpochDays(), newTicker = "POL"),
    "POL" to TickerRename("MATIC", LocalDate(2024, 9, 13).toEpochDays()),
)

/** A close ratio beyond this between two weeks is another asset, not a market move. */
private const val LEVEL_SHIFT_FACTOR = 20.0

/** Days on each side of a candidate shift (one wild tick is no shift). */
private const val LEVEL_SHIFT_SPAN = 7

/** A candle gap longer than this is a trading halt. */
private const val RELIST_GAP_DAYS = 3L

/** A close ratio across a halt beyond this is another coin under the ticker. */
private const val RELIST_FACTOR = 5.0

/** Most days between the older part's last day and the winner's first. */
private const val MAX_STITCH_GAP_DAYS = 7L

/** Largest relative difference where the two sources still describe one asset. */
private const val STITCH_TOLERANCE = 0.25

private fun median(values: List<Double>): Double = values.sorted().let { it[it.size / 2] }

private fun ratioBeyond(a: Double, b: Double, factor: Double) = a / b > factor || b / a > factor

/**
 * The part of [series] after its last level shift: a week whose median
 * close is more than [LEVEL_SHIFT_FACTOR] off the week before, or a close
 * more than [RELIST_FACTOR] off across a trading halt, is a ticker reused
 * for another coin (Binance's LUNA: Terra Classic, halted, then Terra 2.0),
 * and the days before it are that other coin.
 */
internal fun sinceLastLevelShift(series: List<Pair<Long, Double>>): List<Pair<Long, Double>> {
    for (i in series.size - 1 downTo 1) {
        val (before, after) = series[i - 1].second to series[i].second
        // A ticker relisted after a trading halt: candles stop, then resume elsewhere.
        if (series[i].first - series[i - 1].first > RELIST_GAP_DAYS && ratioBeyond(after, before, RELIST_FACTOR)) {
            return series.subList(i, series.size)
        }
        if (i < LEVEL_SHIFT_SPAN || i > series.size - LEVEL_SHIFT_SPAN) continue
        if (!ratioBeyond(after, before, LEVEL_SHIFT_FACTOR)) continue
        val weekBefore = median(series.subList(i - LEVEL_SHIFT_SPAN, i).map { it.second })
        val weekAfter = median(series.subList(i, i + LEVEL_SHIFT_SPAN).map { it.second })
        if (ratioBeyond(weekAfter, weekBefore, LEVEL_SHIFT_FACTOR)) return series.subList(i, series.size)
    }
    return series
}

/**
 * [other]'s days before [winner]'s first day, when the two agree: on the
 * shared days the median ratio is within [STITCH_TOLERANCE], or without
 * shared days the last older close is within it of the winner's first
 * close at most [MAX_STITCH_GAP_DAYS] later. [sameCoin] = the ticker was
 * checked by hand: a longer gap (a delisting on one side) is no other asset
 * then, unless the prices are [RELIST_FACTOR] apart. Null = nothing older or
 * a different asset.
 */
internal fun olderPart(
    winner: List<Pair<Long, Double>>,
    other: List<Pair<Long, Double>>,
    sameCoin: Boolean = false,
): List<Pair<Long, Double>>? {
    val start = winner.first().first
    val older = other.filter { it.first < start }
    if (older.isEmpty()) return null
    val winnerByDay = winner.toMap()
    val ratios = other.mapNotNull { (day, p) -> winnerByDay[day]?.let { p / it } }
    val ratio = if (ratios.isNotEmpty()) {
        median(ratios)
    } else {
        if (start - older.last().first > MAX_STITCH_GAP_DAYS) {
            return older.takeIf { sameCoin && !ratioBeyond(older.last().second, winner.first().second, RELIST_FACTOR) }
        }
        older.last().second / winner.first().second
    }
    return older.takeIf { kotlin.math.abs(ratio - 1.0) <= STITCH_TOLERANCE }
}

/**
 * Courtesy spacing between one source's calls: each call waits until
 * [spacingMs] after the previous one. Blocking - the callers run on IO.
 */
class CallSpacer(private val spacingMs: Long) {
    private val nextCallMs = atomic(0L)

    fun space() {
        val now = nowMs()
        val target = nextCallMs.value
        if (now < target) PlatformThread.sleep(target - now)
        nextCallMs.value = maxOf(now, target) + spacingMs
    }
}

/**
 * One daily candle of a deep source. [traded] = false for a day without
 * volume: a pair that stopped trading keeps answering its last close
 * (Crypto.com's CUDOS_USD at 0.0106233 since the 2024-09-30 migration, 10x
 * the live coin) - that is no price, but the page still moves the cursor.
 */
data class Candle(val day: Long, val close: Double, val traded: Boolean = true)

/** The traded candles as (day, close) points; null when none. */
internal fun List<Candle>.prices(): List<Pair<Long, Double>>? =
    filter { it.traded }.map { it.day to it.close }.ifEmpty { null }

/** A candle's volume field: exactly 0 = not traded; missing or unreadable = traded. */
internal fun tradedVolume(volume: String?): Boolean = volume?.toDoubleOrNull() != 0.0

/** The (day, close) points of [byDay] inside [fromDay]..[toDay], ascending; null when none. */
internal fun trimWindow(fromDay: Long, toDay: Long, byDay: Map<Long, Double>): List<Pair<Long, Double>>? =
    byDay.entries.filter { it.key in fromDay..toDay }.sortedBy { it.key }.map { it.key to it.value }.ifEmpty { null }
