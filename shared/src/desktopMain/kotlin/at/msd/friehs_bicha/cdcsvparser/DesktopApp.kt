package at.msd.friehs_bicha.cdcsvparser

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.WipeHooks
import at.msd.friehs_bicha.cdcsvparser.core.clearStoredData
import at.msd.friehs_bicha.cdcsvparser.core.refreshPricesIfStale
import at.msd.friehs_bicha.cdcsvparser.core.wipeHooks
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppStart
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PcSettings
import at.msd.friehs_bicha.cdcsvparser.ui.platform.isDebugBuild
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.DesktopPdfText
import at.msd.friehs_bicha.cdcsvparser.util.KeyFileCipher
import at.msd.friehs_bicha.cdcsvparser.util.LegacyPrefs
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.PdfText
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecretStore
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.stepCatching
import at.msd.friehs_bicha.cdcsvparser.util.sweepTempFiles
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.files.Path

/**
 * The desktop app's process start: what `App` and `MainActivity` do on
 * Android. The cloud backup, the connected sources and the widgets stay
 * unset - their entries are hidden.
 */
object DesktopApp {
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Where this system keeps an app's data; `XDG_DATA_HOME` / `LOCALAPPDATA` win over the usual places. */
    fun defaultFolder(os: String = System.getProperty("os.name"), env: (String) -> String? = System::getenv, home: String = System.getProperty("user.home")): File {
        val base = when {
            os.startsWith("Windows") -> env("LOCALAPPDATA")?.let(::File) ?: File(home, "AppData/Local")
            os.startsWith("Mac") -> File(home, "Library/Application Support")
            // A relative path is to be ignored (XDG Base Directory Specification).
            else -> env("XDG_DATA_HOME")?.let(::File)?.takeIf { it.isAbsolute } ?: File(home, ".local/share")
        }
        return File(base, "CDCsvParser")
    }

    /** Runs once per process, before the window opens. [folder] holds everything the app stores. */
    fun start(folder: File, debug: Boolean) {
        folder.mkdirs()
        // No app sandbox here: other accounts of the computer stay out.
        KeyFileCipher.ownerOnly(folder)
        installCrashHook()
        val files = folder.toKotlinxPath()
        AppDirs.init(files)
        // Before anything writes: what a killed write left behind.
        files.sweepTempFiles()
        Path(files, SecretStore.TEMP_DIR).sweepTempFiles()
        SecretStore.cipherProvider = { KeyFileCipher(File(folder, "secrets.key")) }
        PdfText.extractor = DesktopPdfText
        isDebugBuild = debug
        pcSettings = PcSettings(folder.path)
        val settings = PreferenceDataStoreFactory.create(PreferenceStore.onCorruption) { File(folder, PreferenceStore.DATASTORE_FILE) }
        wipeHooks = DesktopWipeHooks(settings)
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
        AppStart.ensureStarted(Core)
        background.launch {
            while (true) {
                delay(PRICE_REFRESH_MS)
                stepCatching { CoreService.refreshPricesIfStale() }.onFailure { FileLog.w("DesktopApp", "Price refresh failed: $it") }
            }
        }
    }

    /** A window can stay open for days without being touched: its prices follow like a phone's in the background. */
    private const val PRICE_REFRESH_MS = 6 * 60 * 60 * 1000L

    private val systemLocale: Locale = Locale.getDefault()

    /** The app's own language when one is chosen, with the region of the system where that speaks it. */
    internal fun localeFor(language: String, system: Locale): Locale = when (language) {
        "", system.language -> system
        "de" -> Locale("de", "AT")
        else -> Locale.forLanguageTag(language)
    }

    /**
     * Before the process ends: what is still being written. The core gets at most [limitMs], the settings
     * [SETTINGS_WAIT_MS] more. Never throws: a core that does not answer must not keep the process alive.
     */
    fun finish(limitMs: Long = 10_000, awaitCore: () -> Unit = { CoreService.onCoreThread { } }) {
        // Not a child of the wait: a blocked thread cannot be cancelled, and its late failure would end up here.
        // The core's jobs run in order: behind this one everything asked for before is stored.
        val core = background.launch { stepCatching(awaitCore).onFailure { FileLog.w("DesktopApp", "The core did not finish: $it") } }
        runCatching {
            runBlocking {
                withTimeoutOrNull(limitMs) { core.join() }
                withTimeoutOrNull(SETTINGS_WAIT_MS) { PreferenceStore.replace(emptyMap()).join() }
            }
        }.onFailure { FileLog.w("DesktopApp", "The settings were not awaited: $it") }
    }

    private const val SETTINGS_WAIT_MS = 5_000L

    private fun applyStoredFlags() {
        Privacy.set(UiPrefs.privacyMode)
        SecureScreens.set(UiPrefs.secureScreens)
        Locale.setDefault(localeFor(UiPrefs.language, systemLocale))
        DisplayLocale.refresh()
    }

    /** Leaves an uncaught exception's stack in the app log. */
    private fun installCrashHook() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { FileLog.crash("Crash", "uncaught on '${thread.name}': ${throwable.stackTraceToString()}") }
            previous?.uncaughtException(thread, throwable) ?: throwable.printStackTrace()
        }
    }
}

private object NoLegacyPrefs : LegacyPrefs {
    override fun values(): Map<String, Any?> = emptyMap()
    override fun clear() = true
}

private class DesktopWipeHooks(private val settings: DataStore<Preferences>) : WipeHooks {
    override suspend fun deleteLegacyDatabase() = Unit
    override suspend fun clearPreferences(): Boolean = PreferenceStore.clearAll(settings, NoLegacyPrefs)
    override suspend fun deleteSyncFiles(): Boolean = true
    override suspend fun clearWidgets(): Boolean = true
}
