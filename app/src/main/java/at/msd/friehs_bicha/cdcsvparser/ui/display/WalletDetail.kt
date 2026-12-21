package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.ui.compose.WalletDay
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate

/**
 * One wallet's value per day, from its first day to [today]: the balance
 * held that day (the last ledger day at or before it) times the last close
 * at or before it ([closes] = (epochDay, EUR), ascending; a day before the
 * first close takes the first one). [unitPrice] instead of closes = a fiat
 * wallet at face value. Empty without activity or without any price.
 */
fun walletDailyValues(
    days: List<WalletDay>,
    closes: List<Pair<Long, Double>>,
    today: LocalDate,
    unitPrice: Double? = null,
): List<Pair<LocalDate, Double>> {
    if (days.isEmpty() || (unitPrice == null && closes.isEmpty())) return emptyList()
    val out = ArrayList<Pair<LocalDate, Double>>()
    var dayIndex = 0
    var closeIndex = 0
    var balance = 0.0
    var date = days.first().date
    while (date <= today) {
        while (dayIndex < days.size && days[dayIndex].date <= date) balance = days[dayIndex++].balance
        val epoch = date.toEpochDays()
        while (closeIndex + 1 < closes.size && closes[closeIndex + 1].first <= epoch) closeIndex++
        val price = unitPrice ?: closes[closeIndex].second
        out.add(date to balance * price)
        date = date.plusDays(1)
    }
    return out
}

/**
 * The position's facts row: the unit price, the average cost (Invested per
 * unit; null when the cost is unknown or nothing is held) and today's price
 * change against the last close before today (null without a recent one).
 */
data class PositionFacts(val priceEur: Double?, val avgCostEur: Double?, val dayChange: Double?)

/**
 * How old the previous close may be for a "today" change: a coin trades
 * every day, a security's last close can be Friday's (plus a holiday).
 */
private const val COIN_CLOSE_DAYS = 1L
private const val SECURITY_CLOSE_DAYS = 4L

fun positionFacts(row: WalletRow, closes: List<Pair<Long, Double>>, today: LocalDate): PositionFacts {
    val held = row.amountValue > 0.0
    val price = if (held && !row.unpriced && row.assetValue > 0.0) row.assetValue / row.amountValue else null
    val avgCost = if (held && !row.costUnknown && row.costEur > 0.0) row.costEur / row.amountValue else null
    val yesterday = today.toEpochDays() - 1
    val oldest = today.toEpochDays() - if (row.part == WalletPart.SECURITIES) SECURITY_CLOSE_DAYS else COIN_CLOSE_DAYS
    // A stale history would label a weeks-old move "today": no figure instead.
    val previous = closes.lastOrNull { it.first <= yesterday && it.second > 0.0 }
        ?.takeIf { it.first >= oldest }?.second
    val change = if (price != null && previous != null) price / previous - 1.0 else null
    return PositionFacts(price, avgCost, change)
}

/**
 * The running Invested per chart point: [flows] (day, EUR; what was paid in
 * or taken out that day) summed up to each point's day; flows before the
 * first point count from the start.
 */
fun investedLine(points: List<Pair<LocalDate, Double>>, flows: List<Pair<LocalDate, Double>>): List<Double> {
    val sorted = flows.sortedBy { it.first }
    var index = 0
    var running = 0.0
    return points.map { (day, _) ->
        while (index < sorted.size && sorted[index].first <= day) running += sorted[index++].second
        running
    }
}

/**
 * The points that draw a running Invested as steps: the first, the last and
 * every one where it changes. MPAndroidChart restarts the dash on each
 * segment, so one segment per day draws solid, or nothing once the segments
 * shrink below a pixel.
 */
fun investedStepIndexes(invested: List<Double>): List<Int> =
    invested.indices.filter { it == 0 || it == invested.lastIndex || invested[it] != invested[it - 1] }

/** The chart indexes of the days a row of the wallet falls on (the trade markers). */
fun markerIndexes(points: List<Pair<LocalDate, Double>>, days: Collection<LocalDate>): List<Int> {
    val wanted = days.toSet()
    return points.indices.filter { points[it].first in wanted }
}
