package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.isFile
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import at.msd.friehs_bicha.cdcsvparser.widget.MonthWidgetStore
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

/**
 * The "delete all data" action (the in-app data-deletion
 * entry point): runs every [DataWipe.STEPS] exactly in order,
 * one side effect per step. The core step is the single
 * cpp-core-thread section (the TM reset + the re-post of the
 * emptied state); every other step is a plain file / DB / store
 * operation off that thread.
 *
 * A failing step does NOT abort the rest of the wipe: the
 * stores are independent (one failing store must not leave the
 * caches and the history behind), and the result reports what
 * the core step managed to clear. The Firebase account and its
 * cloud document are NOT touched - the wipe is client-side
 * state only (the account-delete path owns the cloud side).
 */
suspend fun CoreService.Companion.deleteAllData(): DataWipe.Result {
    // First: a fetch already on the network drops its answer instead
    // of writing the caches deleted below back.
    WipeEpoch.bump()
    var coreStateCleared = false
    var filesDeleted = 0
    for (step in DataWipe.STEPS) {
        when (step) {
            DataWipe.Step.CORE_STATE -> coreStateCleared = clearCoreState()

            DataWipe.Step.CORE_SAVE_FILES,
            DataWipe.Step.PRICE_CACHE_FILES,
            DataWipe.Step.HISTORY_FILES ->
                withContext(Dispatchers.IO) {
                    filesDeleted += when (step) {
                        // The whole fast-start save dir (the core
                        // writes exactly its three state files
                        // there; deleting the directory content
                        // covers any of them present).
                        DataWipe.Step.CORE_SAVE_FILES ->
                            Path(savePath).listFiles()
                                ?.filter { it.isFile }
                                ?.count { it.delete() } ?: 0

                        DataWipe.Step.PRICE_CACHE_FILES ->
                            DataWipe.PRICE_CACHE_FILE_NAMES.count {
                                Path(AppDirs.filesDir, it).delete()
                            }

                        // The upload history list is exactly the
                        // CSV files in the app's files dir (the
                        // history dialog lists the same set).
                        else ->
                            AppDirs.filesDir
                                .listFiles()?.filter { f -> f.isFile && f.name.endsWith(".csv") }
                                ?.count { it.delete() } ?: 0
                    }
                }

            DataWipe.Step.LEGACY_DB ->
                withContext(Dispatchers.IO) { App.deleteLegacyDatabase(App.instance) }

            DataWipe.Step.DATASTORE -> PreferenceHelper.clearAllStored(App.instance)

            DataWipe.Step.PRICE_CACHE_MEMORY -> {
                QuoteStores.clearAll()
                // The coin logos are a price-side cache too (re-fetched on demand).
                withContext(Dispatchers.IO) { AssetLogos.wipe(App.instance) }
            }

            DataWipe.Step.SYNC_SOURCES ->
                withContext(Dispatchers.IO) {
                    filesDeleted += listOf(SyncStore.STATE_FILE, SyncStore.SECRET_FILE)
                        .count { Path(AppDirs.filesDir, it).delete() }
                }

            DataWipe.Step.WIDGET_SNAPSHOT ->
                withContext(Dispatchers.IO) {
                    if (WidgetStore.clear(App.instance)) filesDeleted++
                    if (MonthWidgetStore.clear(App.instance)) filesDeleted++
                }

            // Emptied, not deleted: both writers append to the
            // open path, so a truncated file keeps working.
            DataWipe.Step.LOGS ->
                withContext(Dispatchers.IO) {
                    runCatching { FileLog.clearLog() }
                    runCatching {
                        val coreLog = Path(logFilePath)
                        if (coreLog.exists()) coreLog.writeText("")
                    }
                }
        }
    }
    return DataWipe.Result(coreStateCleared, filesDeleted)
}
