package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import at.msd.friehs_bicha.cdcsvparser.app.NetWorthSnapshot
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.PriceSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.WalletDay
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketEndDay
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketKey
import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import kotlinx.datetime.LocalDate

/**
 * The net-worth line in the chart's buckets ([points]) and how many
 * LEADING buckets carry no balance-sheet part ([withoutSheetCount]: the
 * sheet's daily value is only recorded from some day on, so earlier
 * buckets show tracked money alone - drawn dashed, never back-filled).
 * [estimatedCount] = the leading buckets whose portfolio rests on
 * back-filled prices, as in the value line.
 */
data class NetWorthLine(val points: List<ChartPoint>, val withoutSheetCount: Int, val estimatedCount: Int = 0) {
    /** The leading buckets drawn dashed, for either reason. */
    val dashedCount: Int get() = maxOf(withoutSheetCount, estimatedCount)
}

/** The net-worth line's day-level inputs, parsed once per post. */
data class NetWorthInputs(
    val eurCash: List<WalletDay>,
    val bank: List<Pair<LocalDate, Double>>,
    val sheetLines: List<String>,
    val sheetEmpty: Boolean,
    val foreignCash: ForeignCash = ForeignCash(),
)

/** The cash wallets in other currencies: their days, and each currency's EUR closes (none cached = left out, as in the headline). */
class ForeignCash(
    private val days: Map<String, List<WalletDay>> = emptyMap(),
    private val closes: Map<String, List<Pair<Long, Double>>> = emptyMap(),
) {
    private val rates = closes.filterValues { it.isNotEmpty() }.mapValues { PriceSeries(it.value) }
    private val rated = days.filterKeys { it in rates }

    val firstDay: LocalDate? get() = rated.values.mapNotNull { it.firstOrNull()?.date }.minOrNull()

    /** What they were worth in EUR at the end of [day]; below zero (a deposit no file holds) counts 0, as in the headline. */
    fun eurAt(day: LocalDate): Double = rated.entries.sumOf { (currency, rows) ->
        val balance = rows.lastOrNull { it.date <= day }?.balance?.coerceAtLeast(0.0) ?: 0.0
        if (balance == 0.0) 0.0 else balance * (rates.getValue(currency).priceAt(day.toEpochDays()) ?: 0.0)
    }
}

/**
 * Per bucket, at its last day (today for the open one): the priced
 * portfolio ([value], the chart's VALUE buckets by key) + the EUR cash
 * (a negative buffer counts 0, as in the headline) + [foreignCash] + the bank balance (the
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
    estimatedValue: Int = 0,
    foreignCash: ForeignCash = ForeignCash(),
): NetWorthLine {
    val valueByKey = value.associate { it.key to it.value }
    val starts = listOfNotNull(
        value.firstOrNull()?.let { bucketEndDay(it.key) },
        eurCash.firstOrNull()?.date,
        foreignCash.firstDay,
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
    return sumPerDay(lastDayOf.map { (key, at) -> Triple(key, at, valueByKey[key] ?: 0.0) }, eurCash, bank, sheetLines, sheetEmpty, foreignCash)
        .withEstimatedTo(value.getOrNull(estimatedValue - 1)?.key)
}

private fun NetWorthLine.withEstimatedTo(key: String?): NetWorthLine =
    if (key == null) this else copy(estimatedCount = points.indexOfLast { it.key <= key } + 1)

/**
 * The net-worth line on an intraday frame: per window slot of [value] (the
 * intraday portfolio, keys "YYYY-MM-DD HH:MM"), the slot's priced
 * portfolio + the cash, bank and sheet value held on the slot's day (those
 * three are only known per day, so they step at midnight).
 */
fun intradayNetWorthSeries(
    value: List<ChartPoint>,
    eurCash: List<WalletDay>,
    bank: List<Pair<LocalDate, Double>>,
    sheetLines: List<String>,
    sheetEmpty: Boolean,
    estimatedValue: Int = 0,
    foreignCash: ForeignCash = ForeignCash(),
): NetWorthLine = sumPerDay(
    value.mapNotNull { p -> bucketEndDay(p.key)?.let { Triple(p.key, it, p.value) } },
    eurCash,
    bank,
    sheetLines,
    sheetEmpty,
    foreignCash,
).withEstimatedTo(value.getOrNull(estimatedValue - 1)?.key)

/** Each (key, day, portfolio) + the cash, bank and sheet value held on that day; days ascending. */
private fun sumPerDay(
    slots: List<Triple<String, LocalDate, Double>>,
    eurCash: List<WalletDay>,
    bank: List<Pair<LocalDate, Double>>,
    sheetLines: List<String>,
    sheetEmpty: Boolean,
    foreignCash: ForeignCash,
): NetWorthLine {
    var eurAt = 0
    var bankAt = 0
    var leading = true
    var withoutSheet = 0
    val points = slots.map { (key, at, portfolio) ->
        while (eurAt < eurCash.size && eurCash[eurAt].date <= at) eurAt++
        while (bankAt < bank.size && bank[bankAt].first <= at) bankAt++
        val cash = eurCash.getOrNull(eurAt - 1)?.balance?.coerceAtLeast(0.0) ?: 0.0
        val bankEur = bank.getOrNull(bankAt - 1)?.second ?: 0.0
        val sheet = if (sheetEmpty) 0.0 else NetWorthSnapshot.sheetValueAt(sheetLines, at)
        if (sheet == null && leading) withoutSheet++ else leading = false
        ChartPoint(key, portfolio + cash + foreignCash.eurAt(at) + bankEur + (sheet ?: 0.0))
    }
    return NetWorthLine(points, withoutSheet)
}


/** The two bars under a negative net worth. */
data class AssetsAgainstDebt(val assetsEur: Double, val debtEur: Double)

/** [bankEur] is inside the tracked assets, signed: an overdrawn account is debt, not a smaller asset. */
fun assetsAgainstDebt(snapshot: NetWorthSnapshot, bankEur: Double): AssetsAgainstDebt {
    val overdraft = -minOf(bankEur, 0.0)
    return AssetsAgainstDebt(
        assetsEur = (snapshot.trackedAssetsEur + overdraft).coerceAtLeast(0.0) + snapshot.nonFinancialEur,
        debtEur = snapshot.liabilitiesEur + overdraft,
    )
}
