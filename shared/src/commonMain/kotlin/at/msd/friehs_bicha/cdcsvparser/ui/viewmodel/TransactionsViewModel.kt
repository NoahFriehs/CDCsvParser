package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import at.msd.friehs_bicha.cdcsvparser.wallet.held
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.untilCoreAnswers
import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import at.msd.friehs_bicha.cdcsvparser.transactions.RowKeys
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.display.ActivityFilter
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionRows
import at.msd.friehs_bicha.cdcsvparser.wallet.isRowOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn

/**
 * Flat, deduplicated, date-descending list of all (crypto + card)
 * transactions as pre-formatted rows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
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
                // The other side of a deposit is booked in an outside wallet: nothing the user holds.
                val list = wallets.held()
                val holdings = list.map {
                    ChipOrder.Holding(it.currencyType, it.amount.toDouble(), eurDenominated = it.isCard)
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

    /** The rows matching the search and the filter chips, in the chosen order. */
    val visibleRows: StateFlow<List<TransactionRow>> =
        combine(rows, effectiveFilter) { list, filter -> filter.order.sort(list.filter { row -> filter.matches(row) }) }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /**
     * The search field's text, set as typed: the field must not show the
     * filtered round trip, which runs off the main thread and lags - a field
     * given an older text resets its cursor and the next letters land in
     * front of the first.
     */
    var searchText by mutableStateOf("")
        private set

    fun onSearchChanged(query: String) {
        searchText = query
        activityFilter.value = activityFilter.value.copy(query = query)
    }

    fun onFilterChanged(filter: ActivityFilter) {
        activityFilter.value = filter.copy(query = activityFilter.value.query)
    }

    private val selectedWallet = MutableStateFlow(NO_SELECTION)

    /** The wallet [walletRows] shows. */
    fun selectWallet(walletId: Int) {
        selectedWallet.value = walletId
    }

    /** The asset and the place [walletRows] is limited to; null = every place. */
    private val selectedDepot = MutableStateFlow<Pair<String, String>?>(null)

    fun selectDepot(currency: String, depot: String?) {
        selectedDepot.value = depot?.let { currency to it }
    }

    /** What lies at the chosen place, read again with every post (the rows get new ids); null = no place chosen, or not read yet. */
    val depotPart: StateFlow<DepotPart?> =
        combine(core.transactionsFeed.values, selectedDepot) { _, chosen -> chosen }
            .mapLatest { chosen -> chosen?.let { (currency, depot) -> untilCoreAnswers { core.depotPart(currency, depot) } } }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    /**
     * One flow for the page's lifetime: a page that comes back has its rows in the first frame and keeps its scroll position.
     * Until the chosen place's rows are known there are none: the rows of every place must not stand under its name.
     */
    val walletRows: StateFlow<List<TransactionRow>> =
        combine(rowsForWallet(selectedWallet), selectedDepot, depotPart) { list, chosen, part ->
            when {
                chosen == null -> list
                part == null || part.currency != chosen.first || part.depot != chosen.second -> emptyList()
                else -> {
                    val ids = RowKeys.posted.resolve(part.rowIds, core.transactionsFeed.value.orEmpty())
                    list.filter { it.id in ids }
                }
            }
        }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val drillIds = MutableStateFlow<Set<Int>>(emptySet())

    /** The rows [drillRows] shows, by the ids they had when the figure was read. */
    fun selectRows(ids: Set<Int>) {
        drillIds.value = ids
    }

    val drillRows: StateFlow<List<TransactionRow>> =
        combine(rows, drillIds) { list, ids ->
            val current = core.transactionsFeed.value.orEmpty() + core.cardTransactionsFeed.value.orEmpty()
            val shownIds = RowKeys.posted.resolve(ids, current)
            list.filter { it.id in shownIds }
        }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Rows of the transaction list for whatever wallet the [selectedWalletId] flow points to. */
    fun rowsForWallet(selectedWalletId: Flow<Int>): StateFlow<List<TransactionRow>> =
        pricedRows(
            // The rows must not wait for the wallets: without them the id alone decides.
            combine(allTransactions, selectedWalletId, core.allWalletsFeed.values.onStart { emit(ArrayList()) }, DisplayLocale.current) { all, walletId, wallets, _ ->
                val wallet = wallets.firstOrNull { it.walletId == walletId }
                transactionRows(all.filter { if (wallet == null) it.walletId == walletId else isRowOf(it, wallet) })
            },
        )
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private companion object {
        const val NO_SELECTION = -1
    }
}
