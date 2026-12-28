package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import at.msd.friehs_bicha.cdcsvparser.util.minusDays
import kotlinx.datetime.LocalDate

/**
 * The days a range's change is read from: [line] (one point per day, with its
 * estimated prefix) from the close BEFORE [start] to the end of the bucket
 * [endKey], whatever interval the chart draws. Before the first day there was
 * nothing ([zeroBefore]): a range reaching back that far starts at 0. A
 * touched intraday slot ([slot]) stands for its day.
 */
fun changeLine(line: Pair<List<ChartPoint>, Int>, start: LocalDate?, endKey: String, zeroBefore: Boolean, slot: ChartPoint? = null): Pair<List<ChartPoint>, Int> {
    val (points, estimated) = line
    val firstDay = points.firstOrNull()?.let { bucketEndDay(it.key) } ?: return line
    val end = bucketEndDay(endKey)?.toString() ?: return line
    val base = start?.minusDays(1)?.toString()
    // ISO day keys sort like their days.
    val kept = points.withIndex().filter { (_, p) -> (base == null || p.key >= base) && p.key <= end }
    val lines = kept.map { (_, p) -> if (slot != null && p.key == end) slot else p }
    val prefix = kept.count { it.index < estimated }
    if (!zeroBefore || start != null && start > firstDay) return lines to prefix
    return listOf(ChartPoint(firstDay.minusDays(1).toString(), 0.0)) + lines to if (prefix > 0) prefix + 1 else 0
}
