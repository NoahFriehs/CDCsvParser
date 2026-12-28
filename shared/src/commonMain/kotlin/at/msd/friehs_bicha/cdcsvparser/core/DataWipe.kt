package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.price.AssetValue
import at.msd.friehs_bicha.cdcsvparser.price.CcDeepLedger
import at.msd.friehs_bicha.cdcsvparser.price.FundHoldings
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryProvider

/**
 * The "delete all data" action (the in-app data-deletion entry point):
 * which stores the action wipes, in which order, and what it reports
 * back.
 *
 * This file is pure on purpose: [STEPS] is the single source of truth
 * for the wipe and is JVM-tested (coverage + order); the Android
 * executor ([deleteAllData]) maps each step to exactly one
 * side effect and runs them in this order.
 *
 * The order is a contract:
 *
 * 1. The core TM's in-memory state comes FIRST. It is the source of
 *    truth, and while it still holds the model, other activity (an
 *    auto-save triggered by a balance-sheet mutation, a fast-start
 *    rebuild re-parsing the newest CSV) could re-persist the save files
 *    after the wipe deleted them. With the TM reset first, deleting the
 *    files on disk is the final word. The executor re-posts the emptied
 *    core state in this same step, so the screens converge to the
 *    no-data state instead of holding the pre-wipe model.
 * 2. The derivative stores follow: the core's own save files (fast
 *    start), the retired Room database file, all stored settings, the
 *    refetchable price caches and the uploaded CSV history. None of
 *    them is a source of truth any more once step 1 settled.
 * 3. The in-memory price cache is cleared AFTER its on-disk files, so
 *    the window in which a stale in-memory entry could land in a freshly
 *    deleted cache file is the shortest one (the same property the
 *    settings' cache-delete action has).
 * 4. The logs come last: they name imported rows, and emptying them
 *    after every other step also takes the lines the wipe itself wrote.
 *
 * Deliberately NOT part of the wipe (the client-side-state-only scope):
 * the Firebase account and its cloud document (the account-delete path
 * owns those) and the device Keystore key (a key, not user data; the
 * existing cloud document stays readable to its owner).
 */
object DataWipe {

    enum class Step {
        /** The core TM's import state (one JNI call on the cpp-core thread). */
        CORE_STATE,
        /** The core's persisted save files (the fast-start state). */
        CORE_SAVE_FILES,
        /** The retired Room database file an older install may have left behind. */
        LEGACY_DB,
        /** All stored app settings (the DataStore store + the in-process cache) and the secrets file. */
        DATASTORE,
        /** The on-disk price caches (deep history, symbol map, intraday refinement). */
        PRICE_CACHE_FILES,
        /** The process-local in-memory price cache. */
        PRICE_CACHE_MEMORY,
        /** The imported CSV history files (the upload history list). */
        HISTORY_FILES,
        /** The home-screen widgets' snapshots (the widgets then show their empty state). */
        WIDGET_SNAPSHOT,
        /** The connected sources: their state and the Kraken key (their history files go with HISTORY_FILES). */
        SYNC_SOURCES,
        /** What the process still holds of the settings and the model ([ModelReplaced]). */
        FOLLOWERS,
        /** The app log and the core log (they name imported rows). Last, so the wipe's own lines go too. */
        LOGS,
    }

    /** The exact deletion order the executor runs, one side effect per step. */
    val STEPS: List<Step> = listOf(
        Step.CORE_STATE,
        Step.CORE_SAVE_FILES,
        Step.LEGACY_DB,
        Step.DATASTORE,
        Step.PRICE_CACHE_FILES,
        Step.PRICE_CACHE_MEMORY,
        Step.HISTORY_FILES,
        Step.WIDGET_SNAPSHOT,
        Step.SYNC_SOURCES,
        Step.FOLLOWERS,
        Step.LOGS,
    )

    /**
     * The on-disk price cache files, by name in the app's files
     * directory. One list both wipe paths share: the full wipe deletes
     * them, and the settings' cache-delete action removes exactly these
     * (so adding a cache file can never drift between the two).
     */
    val PRICE_CACHE_FILE_NAMES: List<String> = listOf(
        PriceHistoryProvider.CACHE_FILE_NAME,
        "symbol_id_cache.json",
        "history_prices_intraday.json",
        "stock_prices.json",
        AssetValue.CACHE_FILE_NAME,
        FundHoldings.CACHE_FILE_NAME,
        CcDeepLedger.FILE_NAME,
    )

    /**
     * What the action reports after it has run every step: whether the
     * live core TM could be reset in memory (a live core is needed -
     * the on-disk stores are wiped either way, so the app state is
     * clean on the next start), and the steps that failed or left
     * something behind.
     */
    data class Result(
        val coreStateCleared: Boolean,
        val failed: Set<Step>,
    )
}
