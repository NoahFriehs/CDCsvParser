package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.minusMonths
import at.msd.friehs_bicha.cdcsvparser.util.minusWeeks
import at.msd.friehs_bicha.cdcsvparser.util.minusYears
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import at.msd.friehs_bicha.cdcsvparser.util.plusWeeks
import at.msd.friehs_bicha.cdcsvparser.util.startOfYear
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.number
import kotlinx.datetime.yearMonth
import kotlin.math.roundToLong


/**
 * Pure (JVM-testable) helpers for the overview chart panel: parse the raw
 * "series;YYYY-MM-DD;value" lines produced by the C++ core
 * (TransactionManager::getDailySeries) and bucket the daily points into the
 * user-selected time frame. No Android imports on purpose.
 */

/** The four daily series the core provides. */
enum class ChartSeries(
    val rawKey: String,
    /**
     * Flow series (money put in, spending) are summed per bucket; stock series (assets,
     * P/L, rewards) use the last daily point inside the bucket.
     */
    val isFlow: Boolean,
) {
    /** The core's "spent": the money put into coins and securities. */
    INVESTED("spent", true),
    VALUE("value", false),
    PL("pl", false),
    BONUS("bonus", false),

    /** App-built (no core daily line): portfolio + cash + bank + the balance sheet ([netWorthSeries]). */
    NET_WORTH("networth", false),

    /** App-built from the core's spending days: card + bank payments, never finer than a day ([spendingLine]). */
    SPENT("spending", true);

    companion object {
        val fromRaw: (String) -> ChartSeries? = { key ->
            entries.firstOrNull { it.rawKey == key }
        }

        /** The series the core's daily lines carry (the rest are app-built). */
        val coreSeries: List<ChartSeries> = listOf(INVESTED, VALUE, PL, BONUS)

        /** Chip order: the portfolio value first (the default selection). */
        val chipOrder: List<ChartSeries> = listOf(VALUE, NET_WORTH, SPENT, INVESTED, PL, BONUS)
    }
}

/** User-selectable time frames for the overview charts (UI order: [TimeFrame.menuOrder]). */
enum class TimeFrame {
    WEEK, MONTH, QUARTER, YEAR, DAY, HOURS_6, MINUTES_15;

    companion object {
        /** The interval menu's order: finest to coarsest. */
        val menuOrder: List<TimeFrame> = listOf(MINUTES_15, HOURS_6, DAY, WEEK, MONTH, QUARTER, YEAR)
    }
}

/**
 * The interval a short range draws by itself: 1W at 15 min, 1M at 6 h, as
 * long as the saved interval is a daily one (an intraday pick of the user's
 * own wins) and no custom range is set. null = draw the saved interval.
 * The saved interval never changes, so 3M and longer are daily again.
 */
fun autoIntradayFrame(saved: TimeFrame, range: ChartRange, customRange: Boolean): TimeFrame? {
    if (customRange || saved.intradayFrame != null) return null
    return when (range) {
        ChartRange.ONE_WEEK -> TimeFrame.MINUTES_15
        ChartRange.ONE_MONTH -> TimeFrame.HOURS_6
        else -> null
    }
}

/** An intraday frame's data window. */
data class IntradayFrame(val windowSeconds: Int, val windowDays: Int)

/** The intraday data window of an intraday frame; null for the daily ones. */
val TimeFrame.intradayFrame: IntradayFrame?
    get() = when (this) {
        TimeFrame.HOURS_6 -> IntradayFrame(6 * 3600, 30)
        TimeFrame.MINUTES_15 -> IntradayFrame(15 * 60, 7)
        else -> null
    }

/**
 * The grid start (UTC epoch second) of an intraday frame at [nowTsSec]:
 * "now − the frame window" floored to the frame's slot boundary (a
 * multiple of [IntradayFrame.windowSeconds]). The single source of the
 * window alignment: the chart grid ([flattenIntraday]) and the core's
 * grid-aligned `fromEpoch` contract both derive from it - the frames end
 * at NOW for every export, fresh or stale.
 */
fun intradayGridStart(nowTsSec: Long, frame: IntradayFrame): Long {
    val ws = frame.windowSeconds.toLong()
    val start = nowTsSec - frame.windowDays * DAY_SECONDS
    return start - (start % ws)
}

/**
 * The VISIBLE intraday window of a frame at [nowTsSec]: the frame's
 * default span ([intradayGridStart] until [nowTsSec]) shaped by the active
 * range. A range start inside the span narrows it; a range start before it
 * widens the window back to [cachedDepthStart] (the oldest cached intraday
 * point, floored to the slot grid) - never further, since older slots have
 * no intraday prices. Without a range start (the "All" preset) the default
 * span stays. The custom range bounds are UTC day keys and land exactly on
 * the slot grid (86 400 is a multiple of both frames' slots); the end is
 * EXCLUSIVE and covers the whole end day ([rangeEnd] = today -> up to
 * [nowTsSec], today's partial day as usual).
 *
 * @return the window [start, end) in UTC epoch seconds, or null when the
 *         range leaves no slot.
 */
fun intradayWindow(
    nowTsSec: Long,
    frame: IntradayFrame,
    rangeStart: LocalDate?,
    rangeEnd: LocalDate?,
    cachedDepthStart: Long? = null,
): LongRange? {
    val defaultStart = intradayGridStart(nowTsSec, frame)
    val ws = frame.windowSeconds.toLong()
    val floor = cachedDepthStart
        ?.let { it - it.mod(ws) }
        ?.coerceAtMost(defaultStart)
        ?: defaultStart
    val start = rangeStart?.toEpochDays()?.times(DAY_SECONDS)?.coerceAtLeast(floor)
        ?: defaultStart
    val end = rangeEnd?.toEpochDays()?.plus(1L)?.times(DAY_SECONDS)?.coerceAtMost(nowTsSec)
        ?: nowTsSec
    return if (start < end) start..end else null
}

/**
 * Preset display ranges for the overview chart: each preset is
 * a start-only limit relative to today; a custom (user-picked) range is
 * applied separately via [limitRange] with both bounds set.
 */
enum class ChartRange {
    ALL,
    ONE_WEEK,
    ONE_MONTH,
    THREE_MONTHS,
    YEAR_TO_DATE,
    SIX_MONTHS,
    ONE_YEAR,
    TWO_YEARS,
    FIVE_YEARS;

    /** The oldest date still shown, relative to [today]; null = unlimited. */
    fun startDate(today: LocalDate): LocalDate? = when (this) {
        ALL -> null
        ONE_WEEK -> today.minusWeeks(1)
        ONE_MONTH -> today.minusMonths(1)
        YEAR_TO_DATE -> today.startOfYear()
        THREE_MONTHS -> today.minusMonths(3)
        SIX_MONTHS -> today.minusMonths(6)
        ONE_YEAR -> today.minusYears(1)
        TWO_YEARS -> today.minusYears(2)
        FIVE_YEARS -> today.minusYears(5)
    }

    companion object {
        /** The segmented row, shortest first, Max last (6M / 2Y / 5Y stay off it). */
        val presets: List<ChartRange> = listOf(ONE_WEEK, ONE_MONTH, THREE_MONTHS, YEAR_TO_DATE, ONE_YEAR, ALL)
    }
}

/**
 * The chart interval from its stored name: the user's last pick, kept
 * across tabs and launches. Nothing stored (or an unknown name from an
 * older version) opens on [TimeFrame.DAY].
 */
fun timeFrameFromStored(name: String?): TimeFrame =
    TimeFrame.entries.firstOrNull { it.name == name } ?: TimeFrame.DAY

/**
 * A round y-axis step (1, 2, 2.5 or 5 x 10^n) that splits [span] into at
 * most [lines] intervals; 1 for an empty span.
 */
fun niceStep(span: Double, lines: Int): Double {
    if (!(span > 0.0) || lines <= 0 || span.isInfinite()) return 1.0
    val raw = span / lines
    val magnitude = 10.0.pow(floor(log10(raw)))
    val digit = listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * magnitude >= raw * (1 - 1e-9) }
    return digit * magnitude
}

private fun isWhole(v: Double) = abs(v - kotlin.math.round(v)) < 1e-6

/**
 * A short EUR axis label: whole euros below 1 000, then one decimal with a
 * k / M suffix ("950 €", "1.2k €", "3M €"); a trailing ",0"/".0" is
 * dropped. [localeTag] picks the decimal separator. [step] = the distance
 * between two labels of an axis (0 = a label of its own): more decimals, or
 * the full number, where the short form would repeat.
 */
fun compactEuro(value: Double, localeTag: String, symbol: String = "€", respectPrivacy: Boolean = true, step: Double = 0.0): String {
    if (respectPrivacy && Privacy.hidden) return Privacy.MASK
    val magnitude = abs(value)
    // The unit is picked on the ROUNDED value: 999.6 is "1k €", not "1000 €".
    // Labels every [step] must differ: a step too fine for "k" shows the full number.
    val (unit, suffix) = when {
        magnitude >= 999_950 -> 1_000_000.0 to "M"
        magnitude >= 999.5 && (step <= 0.0 || step >= 50.0) -> 1_000.0 to "k"
        else -> 1.0 to ""
    }
    var decimals = if (unit == 1.0) 0 else 1
    while (step > 0.0 && decimals < 6 && !isWhole(step / unit * 10.0.pow(decimals))) decimals++
    val text = Fmt.fixed(value / unit, decimals, localeTag)
    val trimmed = if (decimals == 0) text else text.trimEnd('0').let { if (it.last().isDigit()) it else it.dropLast(1) }
    return "$trimmed$suffix $symbol"
}

/**
 * The last day a bucket [key] covers: a day or an intraday window key
 * ("YYYY-MM-DD…"), an ISO week ("YYYY-Www", its Sunday), a month, a
 * quarter ("YYYY-Qn") or a year. null = not a bucket key.
 */
fun bucketEndDay(key: String): LocalDate? = runCatching {
    when {
        key.length >= 10 && key[4] == '-' && key[7] == '-' -> LocalDate.parse(key.substring(0, 10))
        key.length == 8 && key[5] == 'W' -> {
            // The ISO week holding Jan 4 is week 1.
            val jan4 = LocalDate(key.substring(0, 4).toInt(), 1, 4)
            val week1Monday = jan4.minusDays((jan4.dayOfWeek.isoDayNumber - 1).toLong())
            week1Monday.plusWeeks(key.substring(6).toLong() - 1).plusDays(6)
        }
        key.length == 7 && key[5] == 'Q' -> YearMonth(key.substring(0, 4).toInt(), key[6].digitToInt() * 3).lastDay
        key.length == 7 && key[4] == '-' -> YearMonth.parse(key).lastDay
        key.length == 4 -> LocalDate(key.toInt(), 12, 31)
        else -> null
    }
}.getOrNull()

/**
 * EUR chart points in the display currency, each bucket at the rate of its
 * last day (the same list back while the display is EUR).
 */
fun List<ChartPoint>.inDisplayCurrency(): List<ChartPoint> {
    if (!DisplayCurrency.converting) return this
    return map { p ->
        val day = bucketEndDay(p.key)
        val shown = if (day == null) {
            DisplayCurrency.fromEur(p.value)
        } else {
            DisplayCurrency.fromEurOn(p.value, day.toEpochDays())
        }
        ChartPoint(p.key, shown)
    }
}

/** One daily point of a series (already EUR-valued where applicable). */
data class DailyPoint(val date: LocalDate, val value: Double)

/** One bucketed point for the chart ([key] feeds [bucketLabel]). */
data class ChartPoint(val key: String, val value: Double)

/**
 * The three stock-series bucket lists + the count of leading ESTIMATED
 * points (first-price back-fill before real history, see
 * [historicalStockSeries]); the bonus series never has an estimated count
 * (it rides the same pricing, so the count applies to value and P/L only).
 */
data class HistoricalSeries(
    val value: List<ChartPoint>,
    val pl: List<ChartPoint>,
    val bonus: List<ChartPoint>,
    val estimatedCount: Int,
)

/**
 * Parses the raw core lines into per-series daily points, in the order the
 * core produced them (one ascending daily block per series). Malformed lines
 * are skipped, not fatal.
 */
fun parseDailySeries(rows: List<String>): Map<ChartSeries, List<DailyPoint>> {
    val result = LinkedHashMap<ChartSeries, MutableList<DailyPoint>>()
    for (row in rows) {
        val parts = row.split(';', limit = 3)
        if (parts.size != 3) continue
        val series = ChartSeries.fromRaw(parts[0]) ?: continue
        val date = runCatching { LocalDate.parse(parts[1]) }.getOrNull() ?: continue
        val value = parts[2].toDoubleOrNull() ?: continue
        result.getOrPut(series) { mutableListOf() }.add(DailyPoint(date, value))
    }
    return result
}

/**
 * True when the Rewards tile has something to say: the reward series has a
 * non-zero day. Before the core's series are posted the answer is unknown,
 * so the tile stays out rather than flash 0.00 € and vanish.
 */
fun hasRewardActivity(dailyRows: List<String>): Boolean =
    parseDailySeries(dailyRows)[ChartSeries.BONUS].orEmpty().any { it.value != 0.0 }

/**
 * Buckets daily [points] (in ascending date order, as the core emits them)
 * into [timeFrame] buckets. Flow series sum per bucket; stock series take
 * the last day of the bucket. Buckets appear in first-occurrence order,
 * which is chronological for ascending input.
 */
fun bucketize(
    points: List<DailyPoint>,
    timeFrame: TimeFrame,
    isFlow: Boolean,
): List<ChartPoint> {
    val buckets = LinkedHashMap<String, Double>()
    for (point in points) {
        val key = bucketKey(point.date, timeFrame)
        buckets[key] = if (isFlow) (buckets[key] ?: 0.0) + point.value else point.value
    }
    return buckets.map { ChartPoint(it.key, it.value) }
}

/**
 * The salary level jumps on the buckets of [points]: (bucket index, the
 * change in whole percent), the first jump per bucket. None on the intraday
 * frames (their keys are slots, a salary moves per month).
 */
fun salaryJumpMarkers(points: List<ChartPoint>, jumps: List<FlowLines.Jump>, timeFrame: TimeFrame): List<Pair<Int, Int>> {
    if (timeFrame.intradayFrame != null || points.isEmpty() || jumps.isEmpty()) return emptyList()
    val index = points.withIndex().associate { it.value.key to it.index }
    return jumps.filter { it.beforeEur > 0.0 }
        .mapNotNull { j -> index[bucketKey(j.day, timeFrame)]?.let { it to ((j.afterEur / j.beforeEur - 1.0) * 100.0).roundToLong().toInt() } }
        .distinctBy { it.first }
        .sortedBy { it.first }
}

/** Fixed-format bucket key (see [bucketLabel] for the display form). */
fun bucketKey(date: LocalDate, timeFrame: TimeFrame): String = when (timeFrame) {
    // One bucket per calendar day (the core's native resolution).
    TimeFrame.DAY,
    // Intraday points already carry the core's window keys -
    // this arm only keeps the compiler happy (never bucketed).
    TimeFrame.HOURS_6,
    TimeFrame.MINUTES_15 -> date.toString()

    TimeFrame.WEEK -> {
        // No week-year type in the date library: ISO-8601 week derived by
        // hand - the week is owned by its Thursday, whose ordinal day in
        // its year gives the week number. `4 - dow` is already in the
        // range [-3, +3] (Mon..Sun), i.e. the offset to the OWNING
        // Thursday; no modulo needed (reducing mod 7 would map Fri/Sat/Sun
        // to offsets +6/+5/+4 = NEXT week's Thursday).
        val thursday = date.plusDays((4 - date.dayOfWeek.isoDayNumber).toLong())
        thursday.year.toString().padStart(4, '0') + "-W" + ((thursday.dayOfYear - 1) / 7 + 1).toString().padStart(2, '0')
    }

    TimeFrame.MONTH -> {
        val ym = date.yearMonth
        ym.year.toString().padStart(4, '0') + "-" + ym.month.number.toString().padStart(2, '0')
    }

    TimeFrame.QUARTER -> {
        // No year-quarter type in the date library - derive it.
        date.year.toString().padStart(4, '0') + "-Q" + ((date.month.number - 1) / 3 + 1)
    }

    TimeFrame.YEAR -> date.year.toString().padStart(4, '0')
}
