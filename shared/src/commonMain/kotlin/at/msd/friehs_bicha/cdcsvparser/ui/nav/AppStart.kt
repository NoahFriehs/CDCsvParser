package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import kotlin.concurrent.Volatile

/**
 * Starts the core once per process. On Android the launcher activity
 * does it first; a process that opens without it (Android restores the last screen
 * after killing the app in the background) starts it from the main activity,
 * or every screen stays empty.
 */
object AppStart {

    @Volatile private var started = false

    /** Fast start: "Store data local" + "Enable fast start" on and a saved state present. */
    fun localModel(): Boolean =
        LocalData.keeps &&
            StartupPrefs.fastStartEnabled &&
            StartupPrefs.isDataLocal &&
            StartupPrefs.isAppModelSavedLocal

    /** The launcher ran the fast start itself. */
    fun markStarted() {
        started = true
    }

    /** The fast start (shown like an import), else the saved model; nothing when already started. */
    fun ensureStarted(core: CoreSource) {
        if (started) return
        started = true
        if (localModel()) {
            core.fastStart()
            ImportDispatch.restoreStarted()
        } else {
            core.loadSavedModel()
        }
    }
}
