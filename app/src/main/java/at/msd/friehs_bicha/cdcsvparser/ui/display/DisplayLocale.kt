package at.msd.friehs_bicha.cdcsvparser.ui.display

import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The locale (a BCP-47 tag) row texts are formatted in. View-models
 * outlive the activity recreation a per-app language switch causes, so
 * the rows they formatted would keep the old number format: they re-map
 * whenever this changes.
 */
object DisplayLocale {
    private val tag = MutableStateFlow(Fmt.languageTag())
    val current: StateFlow<String> = tag

    /** Picks up the default locale; called on every activity creation. */
    fun refresh() {
        tag.value = Fmt.languageTag()
    }
}
