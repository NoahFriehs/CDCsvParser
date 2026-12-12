package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionRows
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Flat, deduplicated, date-descending list of all (crypto + card)
 * transactions as pre-formatted rows.
 */
class TransactionsViewModel(
    /** The core surface this view-model observes. */
    private val core: CoreSource = Core,
    /** Where the rows are sorted, formatted and filtered (a full ledger is thousands of rows). */
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val allTransactions: StateFlow<List<Transaction>> =
        combine(
            core.transactionsFeed.values,
            core.cardTransactionsFeed.values
        ) { crypto, card ->
            val all: List<Transaction> = crypto + card
            all.distinctBy { it.transactionId }.sortedByDescending { it.date }
        }
            // A full ledger is thousands of rows: sort, format and filter off the main thread.
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val rows: StateFlow<List<TransactionRow>> =
        pricedRows(combine(allTransactions, DisplayLocale.current) { list, _ -> transactionRows(list) })
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /**
     * EUR value held per symbol, for the currency chip order. Re-derived
     * on every wallet post (each price pass re-posts the wallets), priced
     * from the cache only (any age, then the static baseline) — never the
     * network, so it also orders offline.
     */
    val holdingValues: StateFlow<Map<String, Double>> =
        core.allWalletsFeed.values
            .map { wallets ->
                val list = wallets
                val holdings = list.map {
                    ChipOrder.Holding(it.currencyType, it.amount.toDouble(), eurDenominated = it is CroCardWallet)
                }
                val symbols = holdings.filterNot { it.eurDenominated }.map { it.symbol }.distinct()
                ChipOrder.valueBySymbol(holdings, HeldPrices.fromCache(symbols))
            }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    /** The search text and the filter chips (asset, type, source, manual), as chosen. */
    private val activityFilter = MutableStateFlow(ActivityFilter())

    /**
     * The chosen filter limited to what the rows still offer. Derived, not
     * written back: a reload that briefly posts no rows keeps the choice.
     */
    private val effectiveFilter: Flow<ActivityFilter> =
        combine(rows, activityFilter) { list, filter -> filter.within(ActivityFilter.options(list)) }

    val filter: StateFlow<ActivityFilter> =
        effectiveFilter.flowOn(compute).stateIn(viewModelScope, SharingStarted.Lazily, ActivityFilter())

    /** The rows matching the search and the filter chips. */
    val visibleRows: StateFlow<List<TransactionRow>> =
        combine(rows, effectiveFilter) { list, filter -> list.filter { row -> filter.matches(row) } }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun onSearchChanged(query: String) {
        activityFilter.value = activityFilter.value.copy(query = query)
    }

    fun onFilterChanged(filter: ActivityFilter) {
        activityFilter.value = filter.copy(query = activityFilter.value.query)
    }

    /** Rows of the transaction list for whatever wallet the [selectedWalletId] flow points to. */
    fun rowsForWallet(selectedWalletId: Flow<Int>): StateFlow<List<TransactionRow>> =
        pricedRows(
            combine(allTransactions, selectedWalletId, DisplayLocale.current) { all, walletId, _ ->
                transactionRows(all.filter { it.walletId == walletId })
            },
        )
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
}
