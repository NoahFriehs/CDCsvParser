package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import kotlin.math.abs
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.util.sortedByKey
import at.msd.friehs_bicha.cdcsvparser.app.DAY_MINUTE
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

// ------------------------------------------------------------------------
// The intraday (sub-daily) series.

/** One core sub-daily wallet line: the RUNNING unpriced token/bonus
 *  position at the start of one fixed [window]. */
data class WalletWindow(val key: String, val balance: Double, val bonus: Double)

/**
 * Parses the core's `getSubDailyWalletSeries` lines ("CUR;YYYY-MM-DD
 * HH:MM;balance;bonus", oldest first per currency) into per-currency
 * window points. Malformed lines are skipped.
 */
fun parseWalletWindows(rows: List<String>): Map<String, List<WalletWindow>> {
    val out = LinkedHashMap<String, MutableList<WalletWindow>>()
    for (row in rows) {
        val parts = row.split(';', limit = 4)
        if (parts.size != 4) continue
        if (toEpochSecond(parts[1]) < 0) continue
        val balance = parts[2].toDoubleOrNull() ?: continue
        val bonus = parts[3].toDoubleOrNull() ?: continue
        if (!balance.isFinite() || !bonus.isFinite()) continue
        out.getOrPut(parts[0]) { mutableListOf() }.add(WalletWindow(parts[1], balance, bonus))
    }
    return out
}

/** Parses the core's `getSubDailySpentSeries` lines ("YYYY-MM-DD HH:MM;
 *  flow") into per-window spent points. */
fun parseSubDailySpent(rows: List<String>): List<ChartPoint> {
    val out = mutableListOf<ChartPoint>()
    for (row in rows) {
        val parts = row.split(';', limit = 2)
        if (parts.size != 2) continue
        if (toEpochSecond(parts[0]) < 0) continue
        val value = parts[1].toDoubleOrNull() ?: continue
        if (!value.isFinite()) continue
        out.add(ChartPoint(parts[0], value))
    }
    return out
}

/** The EUR [value] of [currency] moved in (> 0) or out on [date] without a cost in the ledger. */
data class MovedCoins(val currency: String, val date: LocalDate, val value: Double)

/**
 * [rows] (the core's sub-daily spent rows) with the uncosted transfer legs
 * ([flows], EUR per day) added: the core's flow holds only ledger costs, the
 * daily frames add the same legs, so the intraday P/L ends where the daily
 * one and the P/L card do. A leg is booked in the slots of [walletRows] (the
 * core's sub-daily balances) where its coins came or went that day: booked at
 * midnight, a coin that arrives in the evening read as a loss until then.
 * Several share it by quantity. Rows up to [windowStart] carry the position
 * held before; a leg without a later one stands at its day's first slot.
 */
fun withTransferFlow(
    rows: List<String>,
    flows: List<MovedCoins>,
    walletRows: List<String> = emptyList(),
    windowStart: Long = 0L,
): List<String> {
    if (flows.isEmpty()) return rows
    val sums = HashMap<Long, Double>()
    fun put(at: Long, value: Double) {
        sums[at] = (sums[at] ?: 0.0) + value
    }
    for (p in parseSubDailySpent(rows)) put(toEpochSecond(p.key), p.value)
    val moves = balanceMoves(walletRows, windowStart)
    for (f in flows) {
        if (f.value == 0.0 || !f.value.isFinite()) continue
        val day = f.date.toEpochDays()
        val moved = moves[f.currency].orEmpty().filter { (at, qty) -> at / DAY_SECONDS == day && qty * f.value > 0.0 }
        val total = moved.sumOf { it.second }
        if (moved.isEmpty()) put(day * DAY_SECONDS, f.value)
        else moved.forEach { (at, qty) -> put(at, f.value * (qty / total)) }
    }
    return sums.sortedByKey().map { (ts, v) -> windowKeyOf(ts) + ";" + v }
}

/** Per currency the (slot, quantity) steps of its balance after [windowStart]. */
private fun balanceMoves(walletRows: List<String>, windowStart: Long): Map<String, List<Pair<Long, Double>>> =
    parseWalletWindows(walletRows).mapValues { (_, windows) ->
        var held = 0.0
        windows.mapNotNull { w ->
            val step = w.balance - held
            held = w.balance
            toEpochSecond(w.key).takeIf { it > windowStart }?.let { it to step }
        }
    }

/** The UTC epoch second of a sub-daily window start key ("YYYY-MM-DD
 *  HH:MM"), or -1 when malformed. */
fun toEpochSecond(key: String): Long {
    val m = """(\d{4})-(\d{2})-(\d{2}) (\d{2}):(\d{2})""".toRegex().find(key) ?: return -1L
    val date = runCatching {
        LocalDate(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }.getOrNull() ?: return -1L
    if (m.groupValues[4].toInt() > 23 || m.groupValues[5].toInt() > 59) return -1L
    return date.toEpochDays() * DAY_SECONDS + m.groupValues[4].toLong() * 3600L + m.groupValues[5].toLong() * 60L
}

/** UTC "YYYY-MM-DD HH:MM" (Locale.ROOT: the core's keys are locale-free),
 *  the exact inverse of [toEpochSecond]. */
internal fun windowKeyOf(tsSec: Long): String =
    DAY_MINUTE.format(Instant.fromEpochSeconds(tsSec).toLocalDateTime(TimeZone.UTC))

/**
 * One symbol's intraday pricing on a frame's window grid:
 * (windowStartTsSec, price) pairs covering the whole frame window.
 * [firstRealIndex] is the first pair backed by a REAL price (a candle, a
 * recent daily close, today's live price) - the leading pairs form the
 * dashed estimated region, exactly like [historicalStockSeries].estimat
 * edCount does for the daily frames.
 */
data class IntradayPricing(
    val points: List<Pair<Long, Double>>,
    val firstRealIndex: Int,
)

/** The longest a market stays shut (Easter: Friday to Monday): an older close is an estimate. */
private const val MAX_CLOSE_AGE_DAYS = 4L

/** The longest a refined price stands for the windows after it: an older one is a cache nobody refreshed yet. */
private const val MAX_REFINED_AGE_SECONDS = DAY_SECONDS

/**
 * Flattens one symbol's data onto the frame's window grid: every window
 * takes the last refined price valid AT THE WINDOW (on or before its end,
 * at most [MAX_REFINED_AGE_SECONDS] old);
 * windows the refinement does not reach fall back to the daily close of
 * the window's calendar day (held flat intraday), and windows on or after
 * today pin the LIVE price (the same pin that keeps the daily frames at
 * card parity).
 *
 * @param refined sub-daily (tsSec, price) ascending - may be empty.
 * @param daily daily closes (utcEpochDay, close) ascending - may be empty.
 * @param livePrice the current live price - may be null (keyless/static
 *        symbol with no cached history).
 * @param nowTsSec the current UTC epoch second (defines the grid).
 * @param windowStart the visible window start (default: the frame's grid
 *        start, [intradayGridStart]).
 * @param windowEnd the EXCLUSIVE visible window end (default: now - the
 *        full frame span); a narrowed past window ends the line there.
 * @return the grid pricing, or null when the symbol has NO price source
 *        at all (it then cannot be valued in any frame).
 */
fun flattenIntraday(
    refined: List<Pair<Long, Double>>,
    daily: List<Pair<Long, Double>>,
    livePrice: Double?,
    nowTsSec: Long,
    frame: IntradayFrame,
    windowStart: Long = intradayGridStart(nowTsSec, frame),
    windowEnd: Long = nowTsSec,
): IntradayPricing? {
    val lastDaily = daily.lastOrNull()
    if (refined.isEmpty() && lastDaily == null && livePrice == null) return null
    val ws = frame.windowSeconds.toLong()
    val today = nowTsSec / DAY_SECONDS

    val points = ArrayList<Pair<Long, Double>>()
    var firstRealIndex = Int.MAX_VALUE
    var r = 0
    var d = 0
    for (start in windowStart until windowEnd step ws) {
        val end = start + ws - 1L
        while (r + 1 < refined.size && refined[r + 1].first <= end) r++
        val last = refined.getOrNull(r)?.takeIf { it.first <= end }
        val real = last != null && end - last.first <= MAX_REFINED_AGE_SECONDS
        while (d + 1 < daily.size && daily[d + 1].first <= end / DAY_SECONDS) d++
        val price = when {
            last != null && real -> last.second
            lastDaily != null && (end / DAY_SECONDS) <= lastDaily.first ->
                if ((end / DAY_SECONDS) == today) livePrice ?: lastDaily.second else daily[d].second
            // Neither a close of the day nor a live price: the newer of the two leftovers.
            // A past day after the last close is no day of today's price: the close holds, as on the daily chart.
            else -> livePrice?.takeIf { end / DAY_SECONDS >= today || lastDaily == null }
                ?: last?.takeIf { lastDaily == null || it.first / DAY_SECONDS > lastDaily.first }?.second
                ?: lastDaily?.second ?: refined.firstOrNull()?.second ?: return null
        }
        // A recent daily close is a real price, only a coarser one: the daily
        // chart draws it solid too (a fund never has candles).
        val closeAge = if (daily.isEmpty()) Long.MAX_VALUE else end / DAY_SECONDS - daily[d].first
        val known = real || closeAge in 0..MAX_CLOSE_AGE_DAYS || (livePrice != null && end / DAY_SECONDS == today)
        if (known && firstRealIndex == Int.MAX_VALUE) firstRealIndex = points.size
        points.add(start to price)
    }
    return IntradayPricing(points, if (firstRealIndex == Int.MAX_VALUE) points.size else firstRealIndex)
}

/**
 * The cumulative view of the sub-daily SPENT flow on the frame's window grid
 * (the running-total "Ausgaben" option of the intraday frames): the core's
 * rows are the FULL-LEDGER per-slot flow (fetched with `fromEpoch = 0`,
 * oldest first), and every window slot carries the running total from the
 * export's start - the same inception-relative reference the daily frames'
 * [cumulative] view and the stock series use. The line of any zoom still
 * contains everything spent before the window.
 *
 * Like [historicalWindowState] the output is DENSE on the visible window
 * (`[windowStart until windowEnd)` stepped by the frame): a slot without
 * a spend row carries the previous total (the line connects across quiet
 * windows instead of ending at the last spend slot). Empty input gives an
 * empty list (the panel's "no data" state), but spent rows that ALL fall
 * before the window yield the flat non-zero line of the accumulated total.
 */
fun intradaySpentCumulative(
    spent: List<ChartPoint>,
    nowTsSec: Long,
    frame: IntradayFrame,
    windowStart: Long = intradayGridStart(nowTsSec, frame),
    windowEnd: Long = nowTsSec,
): List<ChartPoint> {
    if (spent.isEmpty()) return emptyList()
    val ws = frame.windowSeconds.toLong()
    val byTs = spent
        .mapNotNull { point ->
            val ts = toEpochSecond(point.key)
            if (ts >= 0L) ts to point.value else null
        }
        .sortedBy { it.first }
    val out = ArrayList<ChartPoint>(byTs.size + 1)
    var i = 0
    var total = 0.0
    for (slot in windowStart until windowEnd step ws) {
        while (i < byTs.size && byTs[i].first <= slot) {
            total += byTs[i].second
            i++
        }
        out.add(ChartPoint(windowKeyOf(slot), total))
    }
    return out
}

/**
 * The frame window of a FULL-LEDGER sub-daily SPENT flow: keeps the rows
 * from [gridStart] up to [windowEnd] (the frame window). Rows before it are pre-
 * window spend - they belong to the P/L / Σ inception reference, not to
 * the visible flow line, which keeps showing only the frame's span.
 * With a [windowEnd] every slot up to it has a point, 0 where nothing was
 * paid: a line between two payments would show money that never moved.
 */
fun windowedSpentFlow(
    spent: List<ChartPoint>,
    gridStart: Long,
    windowEnd: Long? = null,
    slotSeconds: Long = 900L,
): List<ChartPoint> {
    val out = mutableListOf<ChartPoint>()
    for (p in spent) {
        val ts = toEpochSecond(p.key)
        if (ts >= gridStart && (windowEnd == null || ts < windowEnd)) out.add(p)
    }
    if (windowEnd == null) return out
    // Every slot of the window: a quiet one is a real 0, as on the daily frames.
    val paid = out.groupBy { it.key }.mapValues { (_, rows) -> rows.sumOf { it.value } }
    return (gridStart until windowEnd step slotSeconds).map { ts -> windowKeyOf(ts).let { ChartPoint(it, paid[it] ?: 0.0) } }
}

/**
 * The intraday counterpart of [historicalStockSeries]: values the core's
 * sub-daily wallet + spent series per window. The x-grid is the frame's
 * FULL window [gridStart .. nowTsSec) stepped by the frame - taken
 * from [pricing] (every entry shares the SAME grid by construction, see
 * [flattenIntraday]) - NOT the keys present in the data: a stale export
 * carries only the core's opening line (plus flat gaps), and the carried
 * position must ride the whole window re-priced per slot.
 *
 * The running unpriced positions are carried flat where the ledger is
 * quiet ("last core row at or before the slot" - the opening line always
 * precedes every grid slot), valued with the prices valid at the slot.
 * [spent] is the FULL-LEDGER flow: P/L is inception-referenced in every
 * frame (the display frame picks the view, never the calculation), so the
 * pre-window flows sum into the window-open total - the last P/L point
 * telescopes to the G/V card (value - all-time spent), like the daily
 * frames.
 *
 * A slot is "estimated" while the currencies held at that slot and still in
 * their fallback region (before their [IntradayPricing.firstRealIndex] ts)
 * carry a real share of its value ([ReturnSeriesBuilder.ESTIMATED_SHARE]); the
 * dashed prefix runs through the last such slot.
 * Currencies with no [pricing] entry at all cannot be valued and are
 * excluded (the panel only draws what has prices, as on the daily frames);
 * NO priced currency at all yields empty series.
 */
fun historicalWindowState(
    spent: List<ChartPoint>,
    wallet: Map<String, List<WalletWindow>>,
    pricing: Map<String, IntradayPricing>,
): HistoricalSeries {
    val grid = pricing.values.firstOrNull()?.points
        ?: return HistoricalSeries(emptyList(), emptyList(), emptyList(), 0)
    val gridTs = grid.map { it.first }

    val spentByTs = HashMap<Long, Double>(spent.size)
    for (p in spent) {
        val ts = toEpochSecond(p.key)
        if (ts >= 0L) spentByTs[ts] = p.value
    }
    // Inception reference (see the KDoc): the input is the full-ledger
    // flow, so the running total at the window open is the sum of every
    // flow before the first grid slot.
    val firstSlotTs = gridTs.first()
    var spentSoFar = 0.0
    for (p in spent) {
        val ts = toEpochSecond(p.key)
        if (ts in 0L until firstSlotTs) spentSoFar += p.value
    }
    val posIdx = HashMap<String, Int>()
    val balances = HashMap<String, Double>()
    val bonuses = HashMap<String, Double>()
    val valuePoints = mutableListOf<ChartPoint>()
    val plPoints = mutableListOf<ChartPoint>()
    val bonusPoints = mutableListOf<ChartPoint>()
    // First ts at which each currency's pricing is REAL (estimated before).
    val realFrom = HashMap<String, Long>()
    for ((cur, p) in pricing) {
        realFrom[cur] = if (p.firstRealIndex < p.points.size) {
            p.points[p.firstRealIndex].first
        } else {
            Long.MAX_VALUE
        }
    }
    // The last slot in which a currency held AT THAT SLOT is priced from
    // its fallback: a coin bought or sold within the window, or one with
    // shallow intraday data, counts where it is held, not by its balance now.
    var lastEstimated = -1
    for (i in gridTs.indices) {
        val slotTs = gridTs[i]
        for ((cur, list) in wallet) {
            var idx = posIdx[cur] ?: 0
            while (idx < list.size && toEpochSecond(list[idx].key) <= slotTs) {
                balances[cur] = list[idx].balance
                bonuses[cur] = list[idx].bonus
                idx++
            }
            posIdx[cur] = idx
        }
        spentSoFar += spentByTs[slotTs] ?: 0.0

        var value = 0.0
        var bonusValue = 0.0
        var estimatedValue = 0.0
        for ((cur, p) in pricing) {
            val balance = balances[cur] ?: continue
            val bonus = bonuses[cur] ?: 0.0
            if (balance == 0.0 && bonus == 0.0) continue
            // Every pricing entry shares the slot grid (same frame +
            // nowTsSec, [flattenIntraday]): the slot index IS the price
            // index for every currency, no pointer walking needed.
            val price = p.points[i].second
            value += balance * price
            bonusValue += bonus * price
            if (slotTs < (realFrom[cur] ?: 0L)) estimatedValue += abs((balance + bonus) * price)
        }
        // The daily chart's rule: a dust position without prices does not dash the line.
        if (estimatedValue > 0.0 && (value <= 0.0 || estimatedValue >= value * ReturnSeriesBuilder.ESTIMATED_SHARE)) lastEstimated = i
        val key = windowKeyOf(slotTs)
        valuePoints.add(ChartPoint(key, value))
        plPoints.add(ChartPoint(key, value - spentSoFar))
        bonusPoints.add(ChartPoint(key, bonusValue))
    }
    // The chart dashes a prefix: it reaches the last estimated slot, so no
    // estimated slot is drawn solid (a clean slot before it may be dashed).
    return HistoricalSeries(valuePoints, plPoints, bonusPoints, lastEstimated + 1)
}
