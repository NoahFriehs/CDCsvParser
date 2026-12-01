package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletSortKey
import at.msd.friehs_bicha.cdcsvparser.ui.display.sortWalletRows
import at.msd.friehs_bicha.cdcsvparser.ui.display.walletRow
import at.msd.friehs_bicha.cdcsvparser.wallet.CroCardWallet
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * All wallets (outside wallets included when present) as pre-formatted
 * rows, with user-driven sorting and search applied on top.
 */
class WalletsViewModel(
    /** The core surface this view-model observes. */
    private val core: CoreSource = Core,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val sortKey = MutableStateFlow(WalletSortKey.AMOUNT)
    private val sortAscending = MutableStateFlow(false)
    /** With crypto AND card wallets loaded, the list shows one part: true = the card part. */
    private val showCard = MutableStateFlow(false)

    private val walletSource: Flow<List<Wallet>> =
        combine(
            core.allWalletsFeed.values,
            core.walletsFeed.values
        ) { all, plain ->
            if (all?.isNullOrEmpty() == true) (plain ?: emptyList()) else (all ?: emptyList())
        }

    val rows: StateFlow<List<WalletRow>> =
        combine(walletSource, searchQuery, sortKey, sortAscending, showCard) { source, query, key, ascending, card ->
            val parted = if (hasBoth(source)) source.filter { (it is CroCardWallet) == card } else source
            val filtered = if (query.isEmpty()) parted else filterBySearch(parted, query)
            filtered.map { walletRow(it) }
                .let { sortWalletRows(it, key, ascending) }
        }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** True when crypto and card wallets are both loaded (the part chips show). */
    val hasBothParts: StateFlow<Boolean> =
        walletSource.map { hasBoth(it) }.stateIn(viewModelScope, SharingStarted.Lazily, false)

    val cardPartShown: StateFlow<Boolean> = showCard

    fun onPartChanged(card: Boolean) {
        showCard.value = card
    }

    /**
     * Shows the part [walletId] belongs to: a screen opened on a card wallet
     * must not start on the crypto part, where that wallet is not listed.
     */
    fun showPartOf(walletId: Int) {
        viewModelScope.launch {
            showCard.value = walletSource.mapNotNull { isCardPart(it, walletId) }.first()
        }
    }

    private fun hasBoth(wallets: List<Wallet>): Boolean =
        wallets.any { it is CroCardWallet } && wallets.any { it !is CroCardWallet }

    /** Unfiltered, unsorted rows — feeds the allocation overview. */
    val allRows: StateFlow<List<WalletRow>> =
        walletSource.map { source -> source.map { walletRow(it) } }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun onSearchChanged(query: String) {
        searchQuery.value = query.trim()
    }

    fun onSortChanged(key: WalletSortKey, ascending: Boolean) {
        sortKey.value = key
        sortAscending.value = ascending
    }

    private fun filterBySearch(wallets: List<Wallet>, query: String): List<Wallet> {
        if (wallets.isEmpty()) return emptyList()
        return if (wallets.first() is CroCardWallet) {
            wallets.filter {
                (it as CroCardWallet).transactionType.toString().contains(query, ignoreCase = true)
            }
        } else {
            wallets.filter { it.currencyType.contains(query, ignoreCase = true) }
        }
    }
}

/** Whether [walletId] sits in the card part of [wallets]; null = not (yet) loaded. */
internal fun isCardPart(wallets: List<Wallet>, walletId: Int): Boolean? =
    wallets.firstOrNull { it.walletId == walletId }?.let { it is CroCardWallet }
