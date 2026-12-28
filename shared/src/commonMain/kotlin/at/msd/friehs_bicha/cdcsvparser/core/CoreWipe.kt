package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.price.CcDeepLedger
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.SessionFiles
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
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
 * caches and the history behind), and the result names the
 * steps that left something. The Firebase account and its
 * cloud document are NOT touched - the wipe is client-side
 * state only (the account-delete path owns the cloud side).
 */
suspend fun CoreService.Companion.deleteAllData(): DataWipe.Result = withContext(NonCancellable) {
    // Not cancellable: the user may leave the settings page, and half a
    // wipe would bring the data back on the next start.
    // First: a fetch already on the network drops its answer instead
    // of writing the caches deleted below back. The data itself counts as
    // wiped once the core step runs: a wipe refused as busy drops no import.
    WipeEpoch.bump()
    var coreStateCleared = false
    val failed = mutableSetOf<DataWipe.Step>()
    for (step in DataWipe.STEPS) try {
        val clean = when (step) {
            DataWipe.Step.CORE_STATE -> {
                coreStateCleared = clearCoreState()
                true
            }

            // The whole fast-start save dir (the core writes exactly its
            // three state files there; deleting the directory content
            // covers any of them present), and the older set a failed
            // opening of a copy keeps for the next start.
            DataWipe.Step.CORE_SAVE_FILES -> withContext(Dispatchers.IO) { listOf(FullCopy.forget(), SaveHistory.forget(), deleteFilesIn(Path(savePath))).all { it } }

            // The call ledger is written back on purpose, with the month's count only.
            DataWipe.Step.PRICE_CACHE_FILES ->
                withContext(Dispatchers.IO) {
                    deletePriceCacheFiles()
                    (DataWipe.PRICE_CACHE_FILE_NAMES - CcDeepLedger.FILE_NAME).none { Path(AppDirs.filesDir, it).exists() }
                }

            // The upload history list is exactly the CSV files in the
            // app's files dir (the history dialog lists the same set).
            DataWipe.Step.HISTORY_FILES ->
                withContext(Dispatchers.IO) {
                    // And what a killed write left of any file.
                    val listed = deleteFilesIn(AppDirs.filesDir) { it.name.endsWith(".csv") || it.name.endsWith(TEMP_SUFFIX) }
                    // While no data is kept the listing shows the session's files, not one left on the disk.
                    SessionFiles.deleteFromDisk() && listed
                }

            DataWipe.Step.LEGACY_DB ->
                withContext(Dispatchers.IO) {
                    wipeHooks?.deleteLegacyDatabase()
                    true
                }

            // The settings, then the secrets: the stored password and keys go with them.
            DataWipe.Step.DATASTORE -> {
                val settingsGone = wipeHooks?.clearPreferences() ?: true
                val secretsGone = SecretStore.clear()
                SessionFiles.clear()
                // The one setting that survives: without it the app would keep data again unasked.
                if (!LocalData.keeps) StartupPrefs.keepNothing = true
                settingsGone && secretsGone
            }

            DataWipe.Step.PRICE_CACHE_MEMORY -> {
                QuoteStores.clearAll()
                PriceHistoryPass.reset()
                // The coin logos are a price-side cache too (re-fetched on demand).
                withContext(Dispatchers.IO) { AssetLogos.wipe() }
                true
            }

            DataWipe.Step.SYNC_SOURCES ->
                withContext(Dispatchers.IO) {
                    val filesGone = wipeHooks?.deleteSyncFiles() ?: true
                    wipeHooks?.clearCloudCache()
                    filesGone
                }

            DataWipe.Step.WIDGET_SNAPSHOT -> withContext(Dispatchers.IO) { wipeHooks?.clearWidgets() ?: true }

            DataWipe.Step.FOLLOWERS -> {
                val shown = DisplayCurrency.state.value
                val followed = ModelReplaced.follow(ModelReplaced.Reason.WIPE)
                // The emptied state was posted by the first step, in the currency of before.
                if (DisplayCurrency.state.value != shown) orBusy { repostForDisplay() }
                followed
            }

            DataWipe.Step.LOGS -> withContext(Dispatchers.IO) { emptyLogs() }
        }
        if (!clean) failed += step
    } catch (e: CoreBusyException) {
        // The first step: nothing was deleted, the user can try again.
        throw e
    } catch (e: Exception) {
        failed += step
        FileLog.e("CoreWipe", "Wipe step $step failed: ${e::class.simpleName}")
    }
    // Again after the logs were emptied: the line has to outlive them.
    if (failed.isNotEmpty()) FileLog.w("CoreWipe", "Not everything was deleted: $failed")
    DataWipe.Result(coreStateCleared, failed)
}

/** Deletes the files of [dir] that [match]; true when none of them is left. */
internal fun deleteFilesIn(dir: Path, match: (Path) -> Boolean = { true }): Boolean {
    if (!dir.exists()) return true
    val files = dir.listFiles()?.filter { it.isFile && match(it) } ?: return false
    files.forEach { it.delete() }
    return files.none { it.exists() }
}

/**
 * Empties the app log and the core log; false = one could not be written.
 * Emptied, not deleted: both writers append to the open path, so a
 * truncated file keeps working.
 */
internal suspend fun CoreService.Companion.emptyLogs(): Boolean {
    val appLog = !FileLog.getLogFiles().exists() || FileLog.clearLog()
    val coreLog = Path(logFilePath).let { !it.exists() || FileLog.emptyFile(it) }
    return appLog && coreLog
}

/** Deletes the price caches on disk; how many there were. The month's count of paid calls stays: it is no user data. */
internal fun deletePriceCacheFiles(): Int {
    var deleted = 0
    CcDeepLedger.shared.keepCalls {
        deleted = DataWipe.PRICE_CACHE_FILE_NAMES.count { name -> Path(AppDirs.filesDir, name).let { it.exists() && it.delete() } }
    }
    return deleted
}
