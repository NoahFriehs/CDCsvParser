package at.msd.friehs_bicha.cdcsvparser.ui.display

import android.annotation.SuppressLint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * The locale row texts are formatted in. View-models outlive the activity
 * recreation a per-app language switch causes, so the rows they formatted
 * would keep the old number format: they re-map whenever this changes.
 */
object DisplayLocale {
    // Not a constant: refresh() replaces it on every activity creation.
    @SuppressLint("ConstantLocale")
    private val locale = MutableStateFlow(Locale.getDefault())
    val current: StateFlow<Locale> = locale

    /** Picks up the default locale; called on every activity creation. */
    fun refresh() {
        locale.value = Locale.getDefault()
    }
}
