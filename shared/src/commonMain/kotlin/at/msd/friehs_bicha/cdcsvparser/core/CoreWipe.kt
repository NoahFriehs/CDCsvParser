package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.price.CcDeepLedger
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.SessionFiles
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.TEMP_SUFFIX
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.isFile
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import kotlinx.coroutines.IO
import at.msd.friehs_bicha.cdcsvparser.util.SecretStore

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
suspend fun CoreService.Companion.deleteAllData(): DataWipe.Result = withContext(NonCancellable) {
    // Not cancellable: the user may leave the settings page, and half a
    // wipe would bring the data back on the next start.
    // First: a fetch already on the network drops its answer instead
    // of writing the caches deleted below back, and so does a queued import.
    WipeEpoch.bumpData()
    var coreStateCleared = false
    var filesDeleted = 0
    for (step in DataWipe.STEPS) try {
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
                            deletePriceCacheFiles()

                        // The upload history list is exactly the
                        // CSV files in the app's files dir (the
                        // history dialog lists the same set).
                        else ->
                            AppDirs.filesDir
                                // And what a killed write left of any file.
                                .listFiles()?.filter { f -> f.isFile && (f.name.endsWith(".csv") || f.name.endsWith(TEMP_SUFFIX)) }
                                ?.count { it.delete() } ?: 0
                    }
                }

            DataWipe.Step.LEGACY_DB ->
                withContext(Dispatchers.IO) { wipeHooks?.deleteLegacyDatabase() }

            // The settings, then the secrets: the stored password and keys go with them.
            DataWipe.Step.DATASTORE -> {
                wipeHooks?.clearPreferences()
                SecretStore.clear()
                SessionFiles.clear()
                // The one setting that survives: without it the app would keep data again unasked.
                if (!LocalData.keeps) StartupPrefs.keepNothing = true
            }

            DataWipe.Step.PRICE_CACHE_MEMORY -> {
                QuoteStores.clearAll()
                PriceHistoryPass.reset()
                // The coin logos are a price-side cache too (re-fetched on demand).
                withContext(Dispatchers.IO) { AssetLogos.wipe() }
            }

            DataWipe.Step.SYNC_SOURCES ->
                withContext(Dispatchers.IO) {
                    filesDeleted += wipeHooks?.deleteSyncFiles() ?: 0
                    wipeHooks?.clearCloudCache()
                }

            DataWipe.Step.WIDGET_SNAPSHOT ->
                withContext(Dispatchers.IO) {
                    filesDeleted += wipeHooks?.clearWidgets() ?: 0
                }

            // Emptied, not deleted: both writers append to the
            // open path, so a truncated file keeps working.
            DataWipe.Step.LOGS ->
                withContext(Dispatchers.IO) {
                    FileLog.clearLog()
                    val coreLog = Path(logFilePath)
                    if (coreLog.exists()) FileLog.emptyFile(coreLog)
                }
        }
    } catch (e: CoreBusyException) {
        // The first step: nothing was deleted, the user can try again.
        throw e
    } catch (e: Exception) {
        FileLog.e("CoreWipe", "Wipe step $step failed: ${e::class.simpleName}")
    }
    DataWipe.Result(coreStateCleared, filesDeleted)
}

/** Deletes the price caches on disk; how many there were. The month's count of paid calls stays: it is no user data. */
internal fun deletePriceCacheFiles(): Int {
    var deleted = 0
    CcDeepLedger.shared.keepCalls {
        deleted = DataWipe.PRICE_CACHE_FILE_NAMES.count { name -> Path(AppDirs.filesDir, name).let { it.exists() && it.delete() } }
    }
    return deleted
}
