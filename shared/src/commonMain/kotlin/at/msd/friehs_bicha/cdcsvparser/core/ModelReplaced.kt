package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.BenchmarkChoice
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs

/**
 * What the process holds in memory of the model and its settings, and which
 * of it follows when both are replaced from outside. The one list: a new
 * holder goes in here, and the constructor asks for an answer per [Reason].
 */
object ModelReplaced {

    enum class Reason {
        /** A full copy was opened: files, save, price caches and most settings are the copy's. */
        COPY,

        /** Rows from a cloud document without the app's export. One with it is an import, which has its own steps. */
        CLOUD,

        /** Everything was deleted, the settings too. */
        WIPE,
    }

    /** In the order they run. [wipe] false = a step of the wipe does it itself. */
    internal enum class Follower(val copy: Boolean, val cloud: Boolean, val wipe: Boolean, val run: () -> Unit) {
        /** Work asked for on the model before. */
        OLDER_WORK(copy = true, cloud = true, wipe = true, { JobOrigin.modelReplaced() }),

        /** File deletions waiting for their undo time. A cloud load leaves the other files, so what was swiped away still goes. */
        PENDING_DELETES(copy = true, cloud = false, wipe = true, { ImportDispatch.pendingDeletes.callOffAll() }),

        /** What the last import had to say. */
        LAST_PARSE(copy = true, cloud = true, wipe = true, { CoreService.forgetLastParse() }),

        QUOTES(copy = true, cloud = false, wipe = false, { QuoteStores.rereadAll() }),
        PRICE_HISTORY(copy = true, cloud = false, wipe = false, { PriceHistoryPass.reset() }),

        /** Before the next post: its texts are formatted in this currency. */
        DISPLAY_CURRENCY(copy = true, cloud = false, wipe = true, { DisplayRates.applySaved() }),
        BENCHMARK(copy = true, cloud = false, wipe = true, { BenchmarkChoice.reload() }),

        /** Both protect this device: a copy does not carry them. */
        PRIVACY(copy = false, cloud = false, wipe = true, { Privacy.set(UiPrefs.privacyMode) }),
        SCREEN_PROTECTION(copy = false, cloud = false, wipe = true, { SecureScreens.set(UiPrefs.secureScreens) }),
        ;

        fun after(reason: Reason): Boolean = when (reason) {
            Reason.COPY -> copy
            Reason.CLOUD -> cloud
            Reason.WIPE -> wipe
        }
    }

    /** Run once the new files, rows and settings are in place, before the post that shows them. false = one failed; the others ran. */
    fun follow(reason: Reason): Boolean = Follower.entries.filter { it.after(reason) }.map { follower ->
        runCatching(follower.run).onFailure { FileLog.e("ModelReplaced", "$follower did not follow after $reason: $it") }.isSuccess
    }.all { it }
}
