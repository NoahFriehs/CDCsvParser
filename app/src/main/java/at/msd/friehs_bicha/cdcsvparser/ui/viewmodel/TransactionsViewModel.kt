package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import at.msd.friehs_bicha.cdcsvparser.price.HeldPrices
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import at.msd.friehs_bicha.cdcsvparser.ui.display.ChipOrder
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionIcon
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.transactionRows
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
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
) : ViewModel() {

    private val allTransactions: StateFlow<List<Transaction>> =
        combine(
            core.transactionsFeed.values,
            core.cardTransactionsFeed.values
        ) { crypto, card ->
            val all = (crypto ?: emptyList<Transaction>()) +
                (card ?: emptyList<Transaction>())
            all.distinctBy { it.transactionId }.sortedByDescending { it.date }
        }
            // A full ledger is thousands of rows: sort, format and filter off the main thread.
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val rows: StateFlow<List<TransactionRow>> =
        allTransactions.map { transactionRows(it) }
            .flowOn(Dispatchers.Default)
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
                val list = wallets ?: emptyList()
                val holdings = list.map {
                    ChipOrder.Holding(it.currencyType, it.amount.toDouble(), eurDenominated = it is CroCardWallet)
                }
                val symbols = holdings.filterNot { it.eurDenominated }.map { it.symbol }.distinct()
                ChipOrder.valueBySymbol(holdings, HeldPrices.fromCache(symbols))
            }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyMap())

    /** Free-text filter applied client-side over description and currency. */
    private val searchQuery = MutableStateFlow("")

    /** Currency filter for the chip row; null means "all". */
    private val assetFilter = MutableStateFlow<String?>(null)

    /** Type-family filter for the type chip row; empty means "all". */
    private val typeFilter = MutableStateFlow<Set<TransactionIcon>>(emptySet())

    /** The rows another screen opened here (a tax figure's rows); null = all. */
    val drill: StateFlow<TransactionsDrill.Filter?> = TransactionsDrill.filter

    /** The rows matching the current search query, asset chip, type chips and drill-down. */
    val visibleRows: StateFlow<List<TransactionRow>> =
        combine(rows, searchQuery, assetFilter, typeFilter, TransactionsDrill.filter) { list, query, asset, types, drill ->
            val q = query.trim().lowercase()
            list.filter { row ->
                val matchesQuery = q.isEmpty() ||
                    row.description.lowercase().contains(q) ||
                    row.currency.lowercase().contains(q)
                val matchesAsset = asset == null || row.currency == asset
                val matchesType = types.isEmpty() || row.icon in types
                val matchesDrill = drill == null || row.id in drill.ids
                matchesQuery && matchesAsset && matchesType && matchesDrill
            }
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun onSearchChanged(query: String) {
        searchQuery.value = query
    }

    fun onAssetFilterChanged(currency: String?) {
        assetFilter.value = currency
    }

    fun onTypeFilterChanged(types: Set<TransactionIcon>) {
        typeFilter.value = types
    }

    fun onDrillCleared() {
        TransactionsDrill.clear()
    }

    /** Rows of the transaction list for whatever wallet the [selectedWalletId] flow points to. */
    fun rowsForWallet(selectedWalletId: Flow<Int>): StateFlow<List<TransactionRow>> =
        combine(allTransactions, selectedWalletId) { all, walletId ->
            transactionRows(all.filter { it.walletId == walletId })
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
}
