package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.alerting.IosAlerts
import at.msd.friehs_bicha.cdcsvparser.core.IosBackgroundRefresh
import at.msd.friehs_bicha.cdcsvparser.core.clearStoredData
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.WipeHooks
import at.msd.friehs_bicha.cdcsvparser.core.wipeHooks
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppStart
import at.msd.friehs_bicha.cdcsvparser.ui.platform.isDebugBuild
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.IosBackup
import at.msd.friehs_bicha.cdcsvparser.util.IosPdfText
import at.msd.friehs_bicha.cdcsvparser.util.KeychainSecretCipher
import at.msd.friehs_bicha.cdcsvparser.util.LegacyPrefs
import at.msd.friehs_bicha.cdcsvparser.util.PdfText
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecretStore
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.appendText
import at.msd.friehs_bicha.cdcsvparser.util.deleteRecursively
import at.msd.friehs_bicha.cdcsvparser.util.listFiles
import at.msd.friehs_bicha.cdcsvparser.util.mkdirs
import at.msd.friehs_bicha.cdcsvparser.util.sweepTempFiles
import kotlin.experimental.ExperimentalNativeApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import okio.Path.Companion.toPath
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDomainMask

/**
 * The iOS app's process start: what `App` and `MainActivity` do on Android.
 * The cloud backup, the connected sources and the widgets stay unset - their
 * entries are hidden.
 */
internal object IosApp {
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var started = false

    /**
     * Runs once per process, before the launch ends. Also for a launch in the
     * background: that one shows no screen and loads the model only if it needs it.
     */
    @OptIn(ExperimentalForeignApi::class)
    fun prepare() {
        if (started) return
        started = true
        installCrashHook()
        val files = Path(applicationSupport(), "CDCsvParser")
        files.mkdirs()
        AppDirs.init(files)
        // Before anything writes: what a killed write left behind.
        files.sweepTempFiles()
        Path(files, SecretStore.TEMP_DIR).sweepTempFiles()
        SecretStore.cipherProvider = { KeychainSecretCipher(KeychainSecretCipher.keychainKey(SecretStore.KEY_ALIAS)) }
        PdfText.extractor = IosPdfText
        isDebugBuild = isDebugBinary()
        val settings = PreferenceDataStoreFactory.createWithPath(PreferenceStore.onCorruption) { "$files/${PreferenceStore.DATASTORE_FILE}".toPath() }
        wipeHooks = IosWipeHooks(settings)
        PreferenceStore.init(settings, NoLegacyPrefs)
        LocalData.load()
        FileLog.init()
        CoreService.isInitialized
        applyStoredFlags()
        // A slow start read the defaults above.
        PreferenceHelper.whenLoaded(::applyStoredFlags)
        PreferenceHelper.whenLoaded(LocalData::load)
        background.launch { if (!LocalData.keeps) CoreService.clearStoredData() }
        DisplayLocale.refresh()
        background.launch { DisplayRates.loadAndRefresh() }
        background.launch { IosBackup.start(files) }
        // Copies of the files picked in the last run.
        background.launch { Path(NSTemporaryDirectory()).listFiles()?.forEach { it.deleteRecursively() } }
        IosAlerts.start()
        IosBackgroundRefresh.start()
    }

    /** Before the first frame: the saved model for the screens. */
    fun start() {
        prepare()
        AppStart.ensureStarted(Core)
    }

    @OptIn(ExperimentalForeignApi::class)
    private fun applicationSupport(): String =
        NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String

    private fun applyStoredFlags() {
        Privacy.set(UiPrefs.privacyMode)
        SecureScreens.set(UiPrefs.secureScreens)
    }

    @OptIn(ExperimentalNativeApi::class)
    private fun isDebugBinary(): Boolean = Platform.isDebugBinary

    /** Leaves an uncaught exception's stack in the app log; the app still ends. */
    @OptIn(ExperimentalNativeApi::class)
    private fun installCrashHook() {
        setUnhandledExceptionHook { throwable ->
            // Written here, not queued: the process ends right after.
            if (LocalData.keeps) runCatching { FileLog.getLogFiles().appendText("Crash: ${throwable.stackTraceToString()}\n") }
            // An uncaught coroutine exception would otherwise go on with that part of the app dead.
            terminateWithUnhandledException(throwable)
        }
    }
}

private object NoLegacyPrefs : LegacyPrefs {
    override fun values(): Map<String, Any?> = emptyMap()
    override fun clear() = true
}

private class IosWipeHooks(private val settings: DataStore<Preferences>) : WipeHooks {
    override suspend fun deleteLegacyDatabase() = Unit
    override suspend fun clearPreferences(): Boolean = PreferenceStore.clearAll(settings, NoLegacyPrefs)
    override suspend fun deleteSyncFiles(): Boolean = true
    override suspend fun clearWidgets(): Boolean = true
}
