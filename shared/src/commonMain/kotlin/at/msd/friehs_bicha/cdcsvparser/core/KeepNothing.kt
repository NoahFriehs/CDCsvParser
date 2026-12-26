package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.SessionFiles
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import kotlinx.io.files.Path

/** The log writer holds a line for at most a second before it flushes. */
private const val LOG_FLUSH_MS = 1_500L

/**
 * Switches "Keep no data on this device". On: what is stored goes, the live
 * model and its files stay in memory until the process ends. Off: the live
 * model and its files are stored again. false = on: the mode is on, but a
 * stored file could not be deleted (the next start tries again); off: the
 * files could not be written back, nothing changed. Not cancellable: half a
 * switch would leave data behind.
 *
 * @throws CoreBusyException when the core did not answer; nothing changed.
 */
suspend fun CoreService.Companion.setKeepNothing(on: Boolean): Boolean = withContext(NonCancellable + Dispatchers.IO) {
    if (on) {
        onCoreThread {
            SessionFiles.takeOver()
            LocalData.set(false)
            if (isCoreInitialized) instance.tellCoreToKeep()
        }
        StartupPrefs.keepNothing = true
        return@withContext clearStoredData()
    }
    val stored = onCoreThread {
        try {
            SessionFiles.giveBack()
        } catch (e: IOException) {
            FileLog.e("KeepNothing", "The session's files could not be stored: $e")
            return@onCoreThread false
        }
        if (isCoreInitialized) {
            instance.tellCoreToKeep()
            if (!instance.save(savePath)) FileLog.w("KeepNothing", "Nothing to save yet, or the save failed.")
        }
        true
    }
    if (stored) {
        StartupPrefs.keepNothing = false
        PreferenceStore.storeSessionData()
    }
    stored
}

/**
 * Deletes the user's data from the device's storage: the core's saves, the
 * import files, what the settings say about them, the widget figures, the
 * sync progress and the logs. Also run at a start in this mode: a switch the
 * process did not survive is finished then. false = a save, an import
 * file, a widget figure or a log is still there.
 */
suspend fun CoreService.Companion.clearStoredData(): Boolean = withContext(NonCancellable + Dispatchers.IO) {
    val savesGone = deleteFilesIn(Path(savePath))
    val importsGone = SessionFiles.deleteFromDisk()
    PreferenceStore.dropStoredData()
    wipeHooks?.deleteLegacyDatabase()
    val widgetsGone = wipeHooks?.clearWidgets() ?: true
    wipeHooks?.forgetSyncProgress()
    runCatching { wipeHooks?.clearCloudCache() }.onFailure { FileLog.w("KeepNothing", "The cloud cache was not cleared: $it") }
    delay(LOG_FLUSH_MS)
    val logsEmpty = emptyLogs()
    // After the logs were emptied: the line has to outlive them.
    if (!savesGone) FileLog.w("KeepNothing", "A save could not be deleted.")
    if (!importsGone) FileLog.w("KeepNothing", "An import file could not be deleted.")
    if (!widgetsGone) FileLog.w("KeepNothing", "A widget snapshot could not be deleted.")
    savesGone && importsGone && widgetsGone && logsEmpty
}
