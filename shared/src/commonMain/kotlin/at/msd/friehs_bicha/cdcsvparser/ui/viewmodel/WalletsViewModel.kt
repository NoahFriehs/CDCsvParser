package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.core.untilCoreAnswers
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotHolding
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.display.PartSummary
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletSortKey
import at.msd.friehs_bicha.cdcsvparser.ui.display.depotRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.isBankAccount
import at.msd.friehs_bicha.cdcsvparser.ui.display.parseDepotHoldings
import at.msd.friehs_bicha.cdcsvparser.ui.display.partSummaries
import at.msd.friehs_bicha.cdcsvparser.ui.display.sortWalletRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.unitPriceEur
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletPartOf
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The wallets as pre-formatted rows, one part (crypto, securities, cash)
 * at a time, with the part totals, user-driven sorting and search on
 * top. Outside wallets (transfer bookkeeping) show only on request.
 */
class WalletsViewModel(
    /** The core surface this view-model observes. */
    private val core: CoreSource = Core,
    /** Where the rows are built (every price post rebuilds all of them). */
    private val compute: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")

    /** The search field's text as typed; it outlives the screen with the filter it stands for. */
    var searchText by mutableStateOf("")
        private set
    private val sortKey = MutableStateFlow(WalletSortKey.AMOUNT)
    private val sortAscending = MutableStateFlow(false)
    /** The chosen part; null = the first present one. */
    private val chosenPart = MutableStateFlow<WalletPart?>(null)
    private val showOutside = MutableStateFlow(false)

    private val walletSource: Flow<List<Wallet>> =
        combine(
            core.allWalletsFeed.values,
            core.walletsFeed.values
        ) { all, plain ->
            all.ifEmpty { plain }
        }

    /** Unfiltered, unsorted rows - the part totals and the allocation donut. */
    val allRows: StateFlow<List<WalletRow>> =
        combine(walletSource, transferCosts(core), DisplayLocale.current) { source, costs, _ ->
            source.map { walletRow(it, costs[it.currencyType]) }
        }
            // Formatting every wallet on the main thread made scrolling stutter while prices loaded.
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** What each place holds; read again only when the model's rows change, not with every price. */
    val depotHoldings: StateFlow<List<DepotHolding>> =
        core.transactionsFeed.values.map { parseDepotHoldings(untilCoreAnswers { core.depotLines() }) }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The places with their positions at today's value, the closed ones last. */
    val depots: StateFlow<List<DepotRow>> =
        combine(depotHoldings, allRows) { holdings, wallets -> if (holdings.isEmpty()) emptyList() else depotRows(holdings, wallets, ::unitPriceEur) }
            .flowOn(compute)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The present parts with their totals, display order. */
    val summaries: StateFlow<List<PartSummary>> =
        allRows.map { partSummaries(it) }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The part on screen. */
    val part: StateFlow<WalletPart> =
        combine(chosenPart, summaries) { chosen, present ->
            chosen?.takeIf { c -> present.any { it.part == c } } ?: present.firstOrNull()?.part ?: WalletPart.CRYPTO
        }.stateIn(viewModelScope, SharingStarted.Lazily, WalletPart.CRYPTO)

    val outsideShown: StateFlow<Boolean> = showOutside

    /** True when the part on screen has outside wallets to reveal. */
    val hasOutside: StateFlow<Boolean> =
        combine(allRows, part) { rows, p -> rows.any { it.part == p && it.isOutside } }
            .stateIn(viewModelScope, SharingStarted.Lazily, false)

    val rows: StateFlow<List<WalletRow>> =
        combine(allRows, part, combine(searchQuery, showOutside) { q, o -> q to o }, sortKey, sortAscending) {
                all, p, (query, outside), key, ascending ->
            all.filter { it.part == p && (outside || !it.isOutside) }
                .filter { query.isEmpty() || it.matches(query) }
                .let { sortWalletRows(it, key, ascending) }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun onPartChanged(part: WalletPart) {
        chosenPart.value = part
    }

    fun onOutsideShown(shown: Boolean) {
        showOutside.value = shown
    }

    /**
     * Shows the part [walletId] belongs to: a screen opened on a bank account
     * must not start on the crypto part, where that wallet is not listed.
     */
    fun showPartOf(walletId: Int) {
        viewModelScope.launch {
            val wallet = walletSource.mapNotNull { all -> all.firstOrNull { it.walletId == walletId } }.first()
            chosenPart.value = partOfWallet(listOf(wallet), walletId)
            // Hidden from the rows by default: its page would open on another wallet.
            if (wallet.isOutsideWallet) showOutside.value = true
        }
    }

    fun onSearchChanged(query: String) {
        searchText = query
        searchQuery.value = query.trim()
    }

    fun onSortChanged(key: WalletSortKey, ascending: Boolean) {
        sortKey.value = key
        sortAscending.value = ascending
    }

    private fun WalletRow.matches(query: String): Boolean =
        name.contains(query, ignoreCase = true) || currencyType.contains(query, ignoreCase = true) ||
            title?.contains(query, ignoreCase = true) == true
}

/** The part [walletId] sits in; null = not (yet) loaded. */
internal fun partOfWallet(wallets: List<Wallet>, walletId: Int): WalletPart? =
    wallets.firstOrNull { it.walletId == walletId }?.let { walletPartOf(it.currencyType, it.isCard, it.isBankAccount) }
