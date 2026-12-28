package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate

/** The core's "DAY;<YYYY-MM-DD>;<eur>" lines (card + bank spending, net of refunds), malformed ones left out. */
fun parseSpendDays(rows: List<String>): List<DailyPoint> = rows.mapNotNull { row ->
    val f = row.split(';')
    if (f.size != 3 || f[0] != "DAY") return@mapNotNull null
    val day = runCatching { LocalDate.parse(f[1]) }.getOrNull() ?: return@mapNotNull null
    f[2].toDoubleOrNull()?.takeIf { it.isFinite() }?.let { DailyPoint(day, it) }
}

/**
 * [days] with every day in between as 0, up to [today]: a day without a
 * payment is a real 0, not a gap to draw a line across. Starts one day before
 * the first payment, so a change counted "since" the start holds all of them.
 */
fun denseSpending(days: List<DailyPoint>, today: LocalDate): List<DailyPoint> {
    if (days.isEmpty()) return emptyList()
    val byDay = days.groupingBy { it.date }.fold(0.0) { sum, p -> sum + p.value }
    val last = maxOf(byDay.keys.max(), today)
    return generateSequence(byDay.keys.min().minusDays(1)) { d -> d.plusDays(1).takeIf { it <= last } }
        .map { DailyPoint(it, byDay[it] ?: 0.0) }
        .toList()
}

/** The spending line of a daily [frame] ([dense] = [denseSpending]); [cumulative] = the running total from the first payment. */
fun spendingLine(dense: List<DailyPoint>, frame: TimeFrame, cumulative: Boolean, start: LocalDate?, end: LocalDate?): List<ChartPoint> {
    val buckets = bucketize(dense, frame, isFlow = true)
    return limitRange(if (cumulative) cumulative(buckets) else buckets, 0, frame, start, end).first
}

/** The money put in per day: the core's flow plus the coins moved in without a cost at their day's price. */
fun investedFlow(spent: List<DailyPoint>, transfers: List<DailyPoint>): List<DailyPoint> {
    val moved = transfers.filter { it.value != 0.0 && it.value.isFinite() }
    if (moved.isEmpty()) return spent
    return (spent + moved).groupingBy { it.date }.fold(0.0) { sum, p -> sum + p.value }
        .map { DailyPoint(it.key, it.value) }.sortedBy { it.date }
}

/**
 * The series the chart can offer. Spending needs card or bank payments and
 * belongs to no part; in the overlay of an intraday [frame] it has no place
 * (bank rows know no time of day). The money put in needs an asset; net
 * worth is the whole of it, never a part.
 */
fun offeredSeries(hasSpending: Boolean, hasAssets: Boolean, part: ChartPart, overlay: Boolean, frame: TimeFrame): List<ChartSeries> =
    ChartSeries.chipOrder.filter {
        when (it) {
            ChartSeries.SPENT -> hasSpending && part == ChartPart.ALL && !(overlay && frame.intradayFrame != null)
            ChartSeries.INVESTED -> hasAssets
            ChartSeries.NET_WORTH -> part == ChartPart.ALL
            else -> true
        }
    }
