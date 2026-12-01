package at.msd.friehs_bicha.cdcsvparser.ui.viewmodel

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The rows behind one figure of another screen (a tax year's sales, the
 * rows to check), shown in Activity until cleared.
 */
object TransactionsDrill {

    data class Filter(val label: String, val ids: Set<Int>)

    private val _filter = MutableStateFlow<Filter?>(null)
    val filter: StateFlow<Filter?> = _filter

    fun open(label: String, ids: Collection<Int>) {
        _filter.value = Filter(label, ids.toSet())
    }

    fun clear() {
        _filter.value = null
    }
}
