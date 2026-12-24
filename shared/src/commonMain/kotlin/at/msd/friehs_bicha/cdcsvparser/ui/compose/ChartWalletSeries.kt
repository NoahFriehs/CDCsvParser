package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnSeriesBuilder
import at.msd.friehs_bicha.cdcsvparser.price.FiatCash
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import at.msd.friehs_bicha.cdcsvparser.util.plusWeeks
import kotlin.math.abs
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.onDay
import kotlinx.datetime.yearMonth
import kotlin.concurrent.Volatile

/** One line of the core's per-wallet daily series: running token
 *  `balance` / `bonus` of one currency after one active day. */
data class WalletDay(val date: LocalDate, val balance: Double, val bonus: Double)

/** The last parse: every post's series is read by several screens and rebuilds. */
@Volatile
private var lastWalletParse: Pair<List<String>, Map<String, List<WalletDay>>>? = null

/**
 * Parses the core's `getDailyWalletSeries` lines ("CUR;YYYY-MM-DD;
 * balance;bonus", ascending per currency) into per-currency points.
 * Malformed lines are skipped, not fatal. The same row list (by identity)
 * is parsed once.
 */
fun parseWalletSeries(rows: List<String>): Map<String, List<WalletDay>> {
    lastWalletParse?.let { (cachedRows, parsed) -> if (cachedRows === rows) return parsed }
    val out = LinkedHashMap<String, MutableList<WalletDay>>()
    for (row in rows) {
        val parts = row.split(';', limit = 4)
        if (parts.size != 4) continue
        val date = runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: continue
        val balance = parts[2].toDoubleOrNull() ?: continue
        val bonus = parts[3].toDoubleOrNull() ?: continue
        out.getOrPut(parts[0]) { mutableListOf() }.add(WalletDay(date, balance, bonus))
    }
    lastWalletParse = rows to out
    return out
}

/** The wallets the aggregate chart sums: no cash wallet, as on the cards. */
fun <T> chartAggregateWallets(wallets: Map<String, T>): Map<String, T> = wallets.filterKeys { !FiatCash.isFiat(it) }

/** Which part of the portfolio the aggregate chart sums. */
enum class ChartPart { ALL, CRYPTO, SECURITIES }

/** The wallets of [part] (securities = ISIN wallets, crypto = the rest). */
fun <T> chartPartWallets(wallets: Map<String, T>, part: ChartPart): Map<String, T> = when (part) {
    ChartPart.ALL -> wallets
    ChartPart.CRYPTO -> wallets.filterKeys { !Securities.isIsin(it) }
    ChartPart.SECURITIES -> wallets.filterKeys(Securities::isIsin)
}

/** True when [currencies] hold both crypto and securities (the part chips have a choice). */
fun hasBothChartParts(currencies: Collection<String>): Boolean =
    currencies.any(Securities::isIsin) && currencies.any { !Securities.isIsin(it) }

/** The core's "YYYY-MM-DD;v" spent lines of one part as daily points; malformed lines are skipped. */
fun parsePartSpent(rows: List<String>): List<DailyPoint> = rows.mapNotNull { row ->
    val cut = row.indexOf(';')
    if (cut < 0) return@mapNotNull null
    val date = runCatching { LocalDate.parse(row.substring(0, cut)) }.getOrNull() ?: return@mapNotNull null
    val value = row.substring(cut + 1).toDoubleOrNull() ?: return@mapNotNull null
    DailyPoint(date, value)
}

/**
 * Ascending daily EUR prices of one symbol ((utcEpochDay, price), one point
 * per calendar day, as [CryptoPricesCryptoCompare.getHistory] yields them).
 */
class PriceSeries(val points: List<Pair<Long, Double>>) {

    /**
     * Price applicable to [day]: the last point at or before it. When the
     * position existed BEFORE the first known data point, the first known
     * price is back-filled (0.0 would read as a dead position).
     * Null when the symbol has no prices at all.
     */
    fun priceAt(day: Long): Double? {
        if (points.isEmpty()) return null
        var lo = 0
        var hi = points.size - 1
        var last = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (points[mid].first <= day) { last = mid; lo = mid + 1 } else hi = mid - 1
        }
        return if (last >= 0) points[last].second else points.first().second
    }
}

/**
 * Historical stock series for the value / P/L / rewards chart buckets:
 * each calendar bucket is valued at the prices valid at its END date
 * ("the price of the time it is computed for"), the bucket containing
 * [today] additionally pinned to the live [currentPrices] (card parity),
 * with back-filling before a symbol's first data point.
 *
 * Buckets span the whole range from the first active day to [today]: days
 * without transactions carry the last running balance forward, so the
 * price movement is still visible through quiet periods.
 *
 * @param walletSeries per-currency running token balance / bonus (core's
 *        `getDailyWalletSeries`, ascending per currency)
 * @param prices per-currency daily EUR price history (may be partial while
 *        the fetch pass is still running; symbols without a series
 *        contribute 0)
 * @param spentPoints the core's daily spent flow (the "spent" lines of the
 *        daily series)
 * @param frame the bucket frame
 * @param today the device's current day (pins the last bucket)
 * @return the bucket points (value, P/L, bonus, chronological) plus
 *         [HistoricalSeries.estimatedCount] — the number of LEADING points
 *         priced by first-price back-fill (an estimate) rather than real
 *         history: a bucket is estimated when the symbols held in it without
 *         a real price yet (per symbol, from its own first real day) carry at
 *         least [ReturnSeriesBuilder.ESTIMATED_SHARE] of its value - a dust
 *         coin listed late must not dash the whole line; no history at all
 *         counts too, except the live-price-pinned last bucket.
 *         The count runs through the LAST such bucket, so the dashed
 *         prefix may contain real buckets.
 */
fun historicalStockSeries(
    walletSeries: Map<String, List<WalletDay>>,
    prices: Map<String, PriceSeries>,
    spentPoints: List<DailyPoint>,
    frame: TimeFrame,
    today: LocalDate,
    currentPrices: Map<String, Double> = emptyMap(),
): HistoricalSeries {
    val valuePoints = mutableListOf<ChartPoint>()
    val plPoints = mutableListOf<ChartPoint>()
    val bonusPoints = mutableListOf<ChartPoint>()
    val allDates = walletSeries.values.flatten().map { it.date } + spentPoints.map { it.date }
    if (allDates.isEmpty()) return HistoricalSeries(valuePoints, plPoints, bonusPoints, 0)
    val firstDate = allDates.min()
    // The domain always spans first activity .. today: the bucket that
    // contains today is pinned to the LIVE prices (see below), which keeps
    // the chart's last point equal to the asset cards. (For exports that
    // ended long ago the tail is the constant final balance priced over
    // the last year of available history - the honest reading of "held
    // through today".)
    val pinDay = if (today >= firstDate) today else allDates.max()

    // Calendar end of the bucket containing [date].
    val bucketEndOf: (LocalDate) -> LocalDate = when (frame) {
        TimeFrame.WEEK -> { d ->
            // Sunday of the ISO week (the week is owned by its Thursday).
            d.plusDays(((7 - d.dayOfWeek.isoDayNumber) % 7).toLong())
        }

        TimeFrame.MONTH -> { d -> d.yearMonth.lastDay }

        TimeFrame.QUARTER -> { d ->
            YearMonth(d.year, ((d.month.number - 1) / 3) * 3 + 3).lastDay
        }

        TimeFrame.YEAR -> { d -> LocalDate(d.year, 12, 31) }

        // A day bucket ends on the day itself.
        TimeFrame.DAY -> { d -> d }

        // The intraday frames never reach this daily mapper (they
        // use [historicalWindowState]); identity keeps the when exhaustive.
        TimeFrame.HOURS_6, TimeFrame.MINUTES_15 -> { d -> d }
    }

    // One entry per calendar bucket, first active bucket .. pinDay's bucket.
    val ends = mutableListOf(bucketEndOf(firstDate))
    val lastEnd = bucketEndOf(pinDay)
    while (ends.last() < lastEnd) {
        ends.add(bucketEndOf(ends.last().plusDays(1)))
    }

    // Spent flow grouped per bucket (the domain covers every bucket, so a
    // running sum over the bucket keys is the correct cumulative spent).
    val spentPerBucket = HashMap<String, Double>()
    for (point in spentPoints) {
        val key = bucketKey(point.date, frame)
        spentPerBucket[key] = (spentPerBucket[key] ?: 0.0) + point.value
    }

    // Each symbol's first real history day: before it the symbol rides the
    // first-price back-fill (an estimate). Only symbols HELD in a bucket
    // count - a fund listed later than the others must not mark the
    // buckets before its own purchase as estimated. A symbol without any
    // series is unvalued (it adds nothing), not estimated; with no history
    // at all every bucket but the pinned one is an estimate.
    val realStart = prices.mapNotNull { (cur, s) -> s.points.firstOrNull()?.first?.let { cur to it } }.toMap()
    val noHistory = realStart.isEmpty()

    // Held today at a live price but without any history yet: unvalued until
    // today, its whole value would then read as that day's gain. A share of
    // the total that matters makes every day before an estimate.
    val pinned = walletSeries.mapValues { (cur, days) ->
        abs((days.lastOrNull { it.date <= pinDay }?.balance ?: 0.0) * (currentPrices[cur] ?: 0.0))
    }
    val liveOnly = pinned.filter { (cur, value) ->
        value > 0.0 && cur !in realStart && value >= pinned.values.sum() * ReturnSeriesBuilder.ESTIMATED_SHARE
    }.keys

    // Per currency: one cursor into its ascending running-balance list.
    val cursor = HashMap<String, Int>().apply { walletSeries.keys.forEach { put(it, 0) } }
    var spentSoFar = 0.0
    var estimatedCount = 0
    for (end in ends) {
        val at = minOf(end, pinDay)   // the still-open bucket ends at today
        val key = bucketKey(at, frame)
        var value = 0.0
        var bonus = 0.0
        var estimatedValue = 0.0
        var held = false
        var heldLiveOnly = false
        for ((cur, days) in walletSeries) {
            var i = cursor.getValue(cur)
            while (i < days.size && days[i].date <= at) i++
            cursor[cur] = i
            val last = days.getOrNull(i - 1) ?: continue   // no position yet
            val holds = last.balance != 0.0 || last.bonus != 0.0
            if (holds) held = true
            if (holds && cur in liveOnly) heldLiveOnly = true
            val start = realStart[cur]
            val beforeRealStart = holds && start != null && at.toEpochDays() < start
            val price = if (at == pinDay) {
                // The still-open bucket is valued with the live card prices
                // (card parity), falling back to the history for symbols
                // without a cached live price.
                currentPrices[cur] ?: prices[cur]?.priceAt(at.toEpochDays())
            } else {
                prices[cur]?.priceAt(at.toEpochDays())
            } ?: continue   // no history available for this symbol (yet)
            value += last.balance * price
            bonus += last.bonus * price
            if (beforeRealStart) estimatedValue += abs(last.balance * price)
        }
        val estimated = noHistory && held || heldLiveOnly ||
            estimatedValue > 0.0 && (value <= 0.0 || estimatedValue >= value * ReturnSeriesBuilder.ESTIMATED_SHARE)
        spentSoFar += spentPerBucket[key] ?: 0.0
        // The live-price-pinned bucket is never estimated (it carries the
        // card prices). The dashed region is a prefix: it runs through the
        // LAST estimated bucket, so no estimate is drawn as real.
        if (at != pinDay && estimated) estimatedCount = valuePoints.size + 1
        valuePoints.add(ChartPoint(key, value))
        plPoints.add(ChartPoint(key, value - spentSoFar))
        bonusPoints.add(ChartPoint(key, bonus))
    }
    return HistoricalSeries(valuePoints, plPoints, bonusPoints, estimatedCount)
}

/**
 * The historical trajectory of ONE wallet: its EUR-valued running balance
 * over the same buckets and with the same rules as [historicalStockSeries]
 * (bucket-end pricing, live-price pin for the bucket containing [today],
 * first-price back-fill) - restricted to [cur] alone. No spent flow is
 * passed: a single wallet's trajectory is its valued balance, so the
 * returned P/L line coincides with the value line and only
 * [HistoricalSeries.value] carries meaning.
 *
 * The wallet's OWN price history decides its estimated region: a bucket is
 * estimated when it ends before the currency's first real data point,
 * independent of the other symbols' histories (the aggregate's all-symbols
 * start would misplace the dashed prefix for a wallet whose own history is
 * younger or older).
 *
 * @return the single-wallet series, or null when the wallet has no
 *         activity at all (the panel then shows its empty state instead of
 *         a zero line).
 */
fun walletValueSeries(
    walletSeries: Map<String, List<WalletDay>>,
    prices: Map<String, PriceSeries>,
    cur: String,
    frame: TimeFrame,
    today: LocalDate,
    currentPrices: Map<String, Double> = emptyMap(),
): HistoricalSeries? {
    val days = walletSeries[cur] ?: return null
    if (days.isEmpty()) return null
    val own = prices[cur]
    return historicalStockSeries(
        walletSeries = mapOf(cur to days),
        prices = if (own != null) mapOf(cur to own) else emptyMap(),
        spentPoints = emptyList(),
        frame = frame,
        today = today,
        currentPrices = currentPrices,
    )
}

/**
 * The first day of the [timeFrame] bucket with the given [key] - the
 * inverse of [bucketKey] (both use the hand-rolled ISO-week logic: the
 * week is owned by its Thursday). Null when the key is malformed.
 */
fun bucketStartDate(key: String, timeFrame: TimeFrame): LocalDate? = when (timeFrame) {
    // The key IS the ISO date (inverse of [bucketKey]).
    TimeFrame.DAY -> runCatching { LocalDate.parse(key) }.getOrNull()

    // The intraday window start is embedded in the ISO date prefix.
    TimeFrame.HOURS_6, TimeFrame.MINUTES_15 ->
        runCatching { LocalDate.parse(key.substring(0, 10)) }.getOrNull()

    TimeFrame.WEEK -> {
        val m = """(\d{4})-W(\d{2})""".toRegex().find(key) ?: return null
        val year = m.groupValues[1].toInt()
        val week = m.groupValues[2].toInt()
        // ISO week 1 always contains Jan 4; its owning Thursday has a day
        // number in 1..7, hence week number (day-1)/7+1 == 1. The weekly
        // Thursdays of one ISO year therefore form a 7-day chain starting
        // at week 1's Thursday.
        val jan4 = LocalDate(year, 1, 4)
        val week1Thursday = jan4.plusDays((4 - jan4.dayOfWeek.isoDayNumber).toLong())
        week1Thursday
            .minusDays(week1Thursday.dayOfWeek.isoDayNumber - 1L) // Monday of week 1
            .plusWeeks((week - 1).toLong())
    }

    TimeFrame.MONTH -> runCatching { YearMonth.parse(key).onDay(1) }.getOrNull()

    TimeFrame.QUARTER -> {
        val m = """(\d{4})-Q(\d)""".toRegex().find(key) ?: return null
        val year = m.groupValues[1].toInt()
        val month = (m.groupValues[2].toInt() - 1) * 3 + 1
        runCatching { LocalDate(year, month, 1) }.getOrNull()
    }

    TimeFrame.YEAR -> runCatching { LocalDate(key.toInt(), 1, 1) }.getOrNull()
}

/**
 * Keeps the buckets STARTING on/after [start] and on/before [end] (either
 * side nullable; null + null returns the input unchanged, as the pair is
 * the identity). Returns the kept points plus the adjusted estimated count
 * (how many of the LEADING estimated points survived the filter - see
 * [historicalStockSeries]).
 */
fun limitRange(
    points: List<ChartPoint>,
    estimatedCount: Int,
    timeFrame: TimeFrame,
    start: LocalDate?,
    end: LocalDate? = null,
): Pair<List<ChartPoint>, Int> {
    if (start == null && end == null) return points to estimatedCount
    val keptIndexes = ArrayList<Int>(points.size)
    points.forEachIndexed { index, point ->
        val startOfBucket = bucketStartDate(point.key, timeFrame) ?: return@forEachIndexed
        val keep = (start == null || startOfBucket >= start) &&
            (end == null || startOfBucket <= end)
        if (keep) keptIndexes.add(index)
    }
    val kept = keptIndexes.map { points[it] }
    val keptEstimated = keptIndexes.count { it < estimatedCount }
    return kept to keptEstimated
}

/**
 * The cumulative view of a FLOW series (the chart's running-total "Ausgaben"
 * option): points in input order (the bucket mappers emit them
 * chronologically) become the ascending prefix sum - each bucket's value is
 * "everything spent up to and including this bucket". The keys are unchanged,
 * so the overlay/tooltip/estimated-split logic sees the identical x-set. The
 * reference is the SERIES' START (inception), not whatever window a caller
 * limits afterwards: limit this output with [limitRange] and the first visible
 * bucket still carries all pre-window spend. Empty input gives an empty list.
 */
fun cumulative(points: List<ChartPoint>): List<ChartPoint> {
    var sum = 0.0
    return points.map { point ->
        sum += point.value
        point.copy(value = sum)
    }
}

/**
 * Compact, mostly locale-neutral display label for a bucket key ("MMM yy"
 * follows the device locale like the old monthly chart did).
 */
fun bucketLabel(key: String, timeFrame: TimeFrame): String = when (timeFrame) {
    // The device-locale short date ("15.1.26" in de).
    TimeFrame.DAY -> runCatching { DateFormats.shortDay(LocalDate.parse(key)) }.getOrDefault(key)

    // Intraday keys are the core's window starts ("YYYY-MM-DD
    // HH:MM"): both frames show the date + time ("10-16 06:00",
    // "10-16 06:30") - each frame spans a full week, so a dateless clock
    // time makes every axis label look like one single day.
    TimeFrame.HOURS_6 -> runCatching {
        val (day, hour) = key.split(" ")
        "${day.takeLast(5)} $hour"
    }.getOrDefault(key)

    TimeFrame.MINUTES_15 -> runCatching {
        val (day, time) = key.split(" ")
        "${day.takeLast(5)} $time"
    }.getOrDefault(key)

    TimeFrame.WEEK -> {
        val m = """(\d{4})-W(\d{2})""".toRegex().find(key) ?: return key
        "W${m.groupValues[2]} ${m.groupValues[1].substring(2)}"
    }

    TimeFrame.MONTH -> runCatching {
        DateFormats.axisMonth(YearMonth.parse(key))
    }.getOrDefault(key)

    TimeFrame.QUARTER -> {
        val m = """(\d{4})-Q(\d)""".toRegex().find(key) ?: return key
        "Q${m.groupValues[2]} ${m.groupValues[1].substring(2)}"
    }

    TimeFrame.YEAR -> key
}
