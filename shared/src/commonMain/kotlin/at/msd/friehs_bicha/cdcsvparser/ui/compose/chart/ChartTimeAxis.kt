package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil
import kotlin.math.ceil

/** The labels of the bucket charts' x axis: at the points [indices], named by [label]. */
internal class TimeTicks(val indices: List<Int>, val label: (key: String) -> String)

private const val INTRADAY_LABELS = 7
private const val DAY_LABELS = 6
private const val MONTH_LABELS = 5

/** Up to this many days a day needs no year. */
private const val YEARLESS_DAYS = 200

/** A centered label nearer to the edge than this share of the width would be cut off. */
private const val EDGE = 0.06

/** [labels] points of [count], evenly spread and away from the edges; every point when there are no more. */
private fun spread(count: Int, labels: Int): List<Int> =
    if (count <= labels) (0 until count).toList() else (0 until labels).map { ((it + 0.5) * count / labels).toInt() }

/**
 * Where the axis of [keys] (bucket keys, evenly spaced) carries its labels.
 * An intraday frame names its days, each at its first bucket: a date with a
 * time on every label was too long to read. A long daily range names months.
 */
internal fun timeTicks(keys: List<String>, timeFrame: TimeFrame): TimeTicks {
    if (timeFrame.intradayFrame != null) {
        val starts = (1 until keys.size).filter { keys[it].take(10) != keys[it - 1].take(10) }
        if (starts.size < 2) return TimeTicks(spread(keys.size, 4)) { it.substringAfter(' ') }
        val inside = starts.filter { it >= keys.size * EDGE && it <= keys.size * (1 - EDGE) }
        val step = ceil(inside.size.toDouble() / INTRADAY_LABELS).toInt().coerceAtLeast(1)
        return TimeTicks(inside.filterIndexed { i, _ -> i % step == 0 }, ::dayMonthOf)
    }
    if (timeFrame != TimeFrame.DAY) return TimeTicks(spread(keys.size, DAY_LABELS)) { bucketLabel(it, timeFrame) }
    val first = keys.firstOrNull()?.let(::dayOf)
    val last = keys.lastOrNull()?.let(::dayOf)
    val long = first != null && last != null && first.daysUntil(last) > YEARLESS_DAYS
    return if (long) {
        TimeTicks(spread(keys.size, MONTH_LABELS)) { key -> dayOf(key)?.let { DateFormats.axisMonth(YearMonth(it.year, it.month)) } ?: key }
    } else {
        TimeTicks(spread(keys.size, DAY_LABELS), ::dayMonthOf)
    }
}

private fun dayOf(key: String): LocalDate? = runCatching { LocalDate.parse(key.take(10)) }.getOrNull()

private fun dayMonthOf(key: String): String = dayOf(key)?.let { DateFormats.dayMonth(it) } ?: key
