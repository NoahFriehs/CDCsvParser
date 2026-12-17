package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import java.time.LocalDate

/**
 * The net-worth line in the chart's buckets ([points]) and how many
 * LEADING buckets carry no balance-sheet part ([withoutSheetCount]: the
 * sheet's daily value is only recorded from some day on, so earlier
 * buckets show tracked money alone - drawn dashed, never back-filled).
 */
data class NetWorthLine(val points: List<ChartPoint>, val withoutSheetCount: Int)

/**
 * Per bucket, at its last day (today for the open one): the priced
 * portfolio ([value], the chart's VALUE buckets by key) + the EUR cash
 * (a negative buffer counts 0, as in the headline) + the bank balance (the
 * last `BD` day at or before) + the recorded sheet value (`SV`, the last
 * record at or before). [sheetEmpty] = the user keeps no sheet entries:
 * its value is a real 0 everywhere, nothing is dashed. Pure (JVM-tested);
 * the caller runs it off the main thread.
 */
fun netWorthSeries(
    value: List<ChartPoint>,
    eurCash: List<WalletDay>,
    bank: List<Pair<LocalDate, Double>>,
    sheetLines: List<String>,
    sheetEmpty: Boolean,
    frame: TimeFrame,
    today: LocalDate,
): NetWorthLine {
    val valueByKey = value.associate { it.key to it.value }
    val starts = listOfNotNull(
        value.firstOrNull()?.let { bucketEndDay(it.key) },
        eurCash.firstOrNull()?.date,
        bank.firstOrNull()?.first,
    )
    val first = starts.minOrNull() ?: return NetWorthLine(emptyList(), 0)
    // Each bucket's last covered day, first .. today (a quiet day carries the last state).
    val lastDayOf = LinkedHashMap<String, LocalDate>()
    var day = minOf(first, today)
    while (day <= today) {
        lastDayOf[bucketKey(day, frame)] = day
        day = day.plusDays(1)
    }
    var eurAt = 0
    var bankAt = 0
    var leading = true
    var withoutSheet = 0
    val points = lastDayOf.map { (key, at) ->
        while (eurAt < eurCash.size && eurCash[eurAt].date <= at) eurAt++
        while (bankAt < bank.size && bank[bankAt].first <= at) bankAt++
        val cash = eurCash.getOrNull(eurAt - 1)?.balance?.coerceAtLeast(0.0) ?: 0.0
        val bankEur = bank.getOrNull(bankAt - 1)?.second ?: 0.0
        val sheet = if (sheetEmpty) 0.0 else NetWorthSnapshot.sheetValueAt(sheetLines, at)
        if (sheet == null && leading) withoutSheet++ else leading = false
        ChartPoint(key, (valueByKey[key] ?: 0.0) + cash + bankEur + (sheet ?: 0.0))
    }
    return NetWorthLine(points, withoutSheet)
}
