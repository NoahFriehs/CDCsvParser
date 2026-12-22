package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import androidx.compose.runtime.snapshotFlow
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.priceRows
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.datetime.LocalDate

/**
 * Per currency: the live model's zero-cost movements priced at their day's
 * close. Follows both the core posts and the shared history pass, so a
 * cost that was pending turns into a number once its history arrives.
 */
fun transferCosts(core: CoreSource): Flow<Map<String, TransferCost.Cost>> =
    combine(
        core.chartSeriesFeed.values.map { TransferCost.parse(it.uncosted) }.onStart { emit(emptyList()) },
        snapshotFlow { PriceHistoryPass.history.value to PriceHistoryPass.running.value },
    ) { legs, (history, loading) ->
        TransferCost.price(
            legs = legs,
            history = history.mapValues { it.value.points },
            historyLoading = loading,
            todayPrices = HeldPrices.fromCache(legs.map { it.currency }.distinct()),
        )
    }

/**
 * The rows with their EUR value filled from the shared history pass where
 * the export has none; re-emits when the pass publishes.
 */
fun pricedRows(rows: Flow<List<TransactionRow>>): Flow<List<TransactionRow>> =
    combine(
        rows,
        snapshotFlow { PriceHistoryPass.history.value to PriceHistoryPass.running.value },
    ) { list, (history, loading) ->
        val symbols = list.filter { it.needsPrice }.map { it.currency }.distinct()
        if (symbols.isEmpty()) {
            list
        } else {
            if (!loading) joinPass(list, history)
            priceRows(
                rows = list,
                history = history.filterKeys { it in symbols }.mapValues { it.value.points },
                historyLoading = loading,
                todayPrices = HeldPrices.fromCache(symbols),
            )
        }
    }

/**
 * Symbols whose history does not reach back to their oldest unpriced row
 * join the shared pass: a list opened before the overview ran it would
 * otherwise price them at today's value for good. The pass's publish
 * re-emits the rows; a range it cannot fetch is not asked for again.
 */
private fun joinPass(rows: List<TransactionRow>, history: Map<String, PriceHistoryProvider.DailyPrices>) {
    val today = LocalDate.now().toEpochDays()
    rows.filter { it.needsPrice && it.day != null }
        .groupBy { it.currency }
        .forEach { (symbol, own) ->
            val oldest = own.mapNotNull { it.day }.minOf { it.toEpochDays() }
            val first = history[symbol]?.points?.firstOrNull()?.first
            if (first == null || first > oldest) PriceHistoryPass.ensureAlso(symbol, (today - oldest + 1).toInt())
        }
}
