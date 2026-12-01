package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.ui.compose.WalletDay
import java.time.LocalDate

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
    while (!date.isAfter(today)) {
        while (dayIndex < days.size && !days[dayIndex].date.isAfter(date)) balance = days[dayIndex++].balance
        val epoch = date.toEpochDay()
        while (closeIndex + 1 < closes.size && closes[closeIndex + 1].first <= epoch) closeIndex++
        val price = unitPrice ?: closes[closeIndex].second
        out.add(date to balance * price)
        date = date.plusDays(1)
    }
    return out
}
