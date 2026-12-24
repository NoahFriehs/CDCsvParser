package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.transactions.RowKeys
import at.msd.friehs_bicha.cdcsvparser.transactions.Transaction
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory

/** Detail screen state for a single transaction (looked up by id). */
sealed interface TransactionDetailState {
    /** The flows have not produced a result yet. */
    data object Loading : TransactionDetailState

    data class Found(val transaction: Transaction) : TransactionDetailState

    /** Result resolved, no such transaction. */
    data object Missing : TransactionDetailState
}

class TransactionDetailViewModel(
    private val transactionId: Int,
    /** The core surface this view-model observes. */
    private val core: CoreSource = Core,
) : ViewModel() {

    val state: StateFlow<TransactionDetailState> =
        combine(
            core.transactionsFeed.values,
            core.cardTransactionsFeed.values
        ) { crypto, card ->
            val all: List<Transaction> =
                crypto + card
            val id = RowKeys.posted.resolve(listOf(transactionId), all).single()
            all.firstOrNull { it.transactionId == id }
                ?.let { TransactionDetailState.Found(it) }
                ?: TransactionDetailState.Missing
        }
            .stateIn(viewModelScope, SharingStarted.Lazily, TransactionDetailState.Loading)

    companion object {
        fun factory(transactionId: Int): ViewModelProvider.Factory =
            viewModelFactory { initializer { TransactionDetailViewModel(transactionId) } }
    }
}
