package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreSource
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import kotlin.concurrent.Volatile
import kotlinx.atomicfu.atomic

/**
 * Starts the core once per process. On Android the launcher activity
 * does it first; a process that opens without it (Android restores the last screen
 * after killing the app in the background) starts it from the main activity,
 * or every screen stays empty.
 */
object AppStart {

    private val started = atomic(false)

    /** Fast start: "Store data local" + "Enable fast start" on and a saved state present. */
    fun localModel(): Boolean =
        LocalData.keeps &&
            StartupPrefs.fastStartEnabled &&
            StartupPrefs.isDataLocal &&
            StartupPrefs.isAppModelSavedLocal

    /**
     * True for the first caller of the process: it starts the core. A later
     * launch (a notification or widget tap, the icon after Back) finds the
     * model live; loading it again would parse every file for nothing.
     */
    fun claim(): Boolean {
        val errors = Core.errorCounter.value ?: 0
        if (!started.compareAndSet(expect = false, update = true)) return false
        errorsBefore = errors
        return true
    }

    /** The error count when the start was claimed: it can fail before a screen is there to see it. */
    @Volatile
    internal var errorsBefore = 0
        private set

    internal fun resetForTest() {
        started.value = false
    }

    /** The fast start (shown like an import), else the saved model; nothing when already started. */
    fun ensureStarted(core: CoreSource) {
        if (!claim()) return
        if (localModel()) {
            ImportDispatch.restoreStarted()
            core.fastStart()
        } else {
            core.loadSavedModel()
        }
    }
}
