package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil
import kotlin.math.ceil

/** The labels of the bucket charts' x axis: every [spacing]-th point from [offset] on, named by [label]. */
internal class TimeTicks(val offset: Int, val spacing: Int, val label: (key: String) -> String) {
    fun indices(count: Int): List<Int> = (offset until count step spacing).toList()
}

private const val INTRADAY_LABELS = 7
private const val DAY_LABELS = 6
private const val MONTH_LABELS = 5

/** Up to this many days a day needs no year. */
private const val YEARLESS_DAYS = 200

/**
 * Where the axis of [keys] (bucket keys, evenly spaced) carries its labels.
 * An intraday frame names its days, each at its first bucket: a date with a
 * time on every label was too long to read. A long daily range names months.
 */
internal fun timeTicks(keys: List<String>, timeFrame: TimeFrame): TimeTicks {
    fun every(labels: Int) = ceil(keys.size.toDouble() / labels).toInt().coerceAtLeast(1)
    if (timeFrame.intradayFrame != null) {
        val starts = (1 until keys.size).filter { keys[it].take(10) != keys[it - 1].take(10) }
        if (starts.size < 2) return TimeTicks(0, every(4)) { it.substringAfter(' ') }
        val perDay = starts.zipWithNext { a, b -> b - a }.sorted()[(starts.size - 1) / 2]
        val days = ceil(starts.size.toDouble() / INTRADAY_LABELS).toInt()
        return TimeTicks(starts.first(), perDay * days, ::dayMonthOf)
    }
    if (timeFrame != TimeFrame.DAY) return TimeTicks(0, every(DAY_LABELS)) { bucketLabel(it, timeFrame) }
    val first = keys.firstOrNull()?.let(::dayOf)
    val last = keys.lastOrNull()?.let(::dayOf)
    val long = first != null && last != null && first.daysUntil(last) > YEARLESS_DAYS
    return if (long) {
        TimeTicks(0, every(MONTH_LABELS)) { key -> dayOf(key)?.let { DateFormats.axisMonth(YearMonth(it.year, it.month)) } ?: key }
    } else {
        TimeTicks(0, every(DAY_LABELS), ::dayMonthOf)
    }
}

private fun dayOf(key: String): LocalDate? = runCatching { LocalDate.parse(key.take(10)) }.getOrNull()

private fun dayMonthOf(key: String): String = dayOf(key)?.let { DateFormats.dayMonth(it) } ?: key
