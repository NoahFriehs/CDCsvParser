package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import androidx.compose.runtime.snapshotFlow
import at.msd.friehs_bicha.cdcsvparser.app.networth.TransferCost
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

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
