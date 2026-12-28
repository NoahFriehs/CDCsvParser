package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.runtime.snapshotFlow
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider
import kotlinx.coroutines.flow.conflate

/**
 * Runs [calculate] on the price history of now and again after each publish,
 * until cancelled. Conflated, not a key of the effect: a running pass
 * publishes every few hundred ms and would cancel a longer calculation again
 * and again.
 */
internal suspend fun followHistory(calculate: suspend (Map<String, PriceHistoryProvider.DailyPrices>) -> Unit) =
    follow({ PriceHistoryPass.history.value }, calculate)

/** [followHistory] over any snapshot state. */
internal suspend fun <T> follow(read: () -> T, calculate: suspend (T) -> Unit) =
    snapshotFlow(read).conflate().collect { calculate(it) }
