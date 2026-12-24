package at.msd.friehs_bicha.cdcsvparser.core

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.SessionFiles
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.isFile
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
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
 * model and its files are stored again. false = the files could not be
 * written back, nothing changed. Not cancellable: half a switch would leave
 * data behind.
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
        clearStoredData()
        return@withContext true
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
 * process did not survive is finished then.
 */
suspend fun CoreService.Companion.clearStoredData() = withContext(NonCancellable + Dispatchers.IO) {
    Path(savePath).listFiles()?.filter { it.isFile }?.forEach { it.delete() }
    SessionFiles.deleteFromDisk()
    PreferenceStore.dropStoredData()
    wipeHooks?.deleteLegacyDatabase()
    wipeHooks?.clearWidgets()
    wipeHooks?.forgetSyncProgress()
    runCatching { wipeHooks?.clearCloudCache() }.onFailure { FileLog.w("KeepNothing", "The cloud cache was not cleared: $it") }
    delay(LOG_FLUSH_MS)
    FileLog.clearLog()
    val coreLog = Path(logFilePath)
    if (coreLog.exists()) FileLog.emptyFile(coreLog)
}
