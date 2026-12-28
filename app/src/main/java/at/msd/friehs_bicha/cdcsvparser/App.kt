package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.clearStoredData
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.ConnectedSourcesSection
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.FirebaseCloudAccount
import at.msd.friehs_bicha.cdcsvparser.core.cloudAccount
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.sync.SyncStore
import at.msd.friehs_bicha.cdcsvparser.ui.platform.connectedSourcesPage
import at.msd.friehs_bicha.cdcsvparser.ui.platform.homeWidgets
import at.msd.friehs_bicha.cdcsvparser.ui.platform.buildName
import at.msd.friehs_bicha.cdcsvparser.ui.platform.isDebugBuild
import at.msd.friehs_bicha.cdcsvparser.ui.platform.runPriceCheckNow
import at.msd.friehs_bicha.cdcsvparser.util.AndroidPdfText
import at.msd.friehs_bicha.cdcsvparser.util.CloudMigration
import at.msd.friehs_bicha.cdcsvparser.price.DisplayRates
import at.msd.friehs_bicha.cdcsvparser.util.PdfText
import at.msd.friehs_bicha.cdcsvparser.util.sweepTempFiles
import at.msd.friehs_bicha.cdcsvparser.widget.AndroidHomeWidgets
import at.msd.friehs_bicha.cdcsvparser.work.PriceRefreshWorker
import java.io.PrintWriter
import java.io.StringWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.io.files.Path
import at.msd.friehs_bicha.cdcsvparser.core.AndroidWipeHooks
import at.msd.friehs_bicha.cdcsvparser.core.FirebaseCloudSync
import at.msd.friehs_bicha.cdcsvparser.core.cloudSync
import at.msd.friehs_bicha.cdcsvparser.core.wipeHooks
import at.msd.friehs_bicha.cdcsvparser.price.PriceApiKey
import at.msd.friehs_bicha.cdcsvparser.util.AndroidPreferences
import at.msd.friehs_bicha.cdcsvparser.util.KeystoreSecretCipher
import at.msd.friehs_bicha.cdcsvparser.util.SecretStore

/**
 * Application entry point: boots the crash hook, then the app
 * instances (the platform seams, the preference (DataStore) cache,
 * logging + the core library probe: this class is their single
 * owner) and the periodic price-refresh [PriceRefreshWorker] before any activity runs.
 */
class App : Application() {

    /** Fire-and-forget cloud maintenance and widget redraws (never core-touching). */
    private val cloudScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The languages the widgets were last drawn for. */
    private var drawnLocales: LocaleList? = null

    override fun onCreate() {
        super.onCreate()
        drawnLocales = resources.configuration.locales
        // First, so an early-startup failure still leaves a line behind.
        installCrashHook()
        initAppInstances()
        PriceRefreshWorker.enqueue(this)
        // The one-shot post-update cloud migration (re-encrypts a legacy
        // plaintext document under the key model in force): it is a
        // silent no-op on a signed-out start and retries on the next
        // launch until the document was seen or is handled.
        cloudScope.launch { CloudMigration.runFirstLaunchMigration() }
        cloudScope.launch { deleteLegacyDatabase(this@App) }
        cloudScope.launch { if (!LocalData.keeps) CoreService.clearStoredData() }
        // The display currency's rate (amounts show in EUR until it is known).
        cloudScope.launch { DisplayRates.loadAndRefresh() }
    }

    /**
     * The app's own language setting sends no broadcast to the widget
     * receivers (only the system language does): redraw them here.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val locales = newConfig.locales
        if (locales == drawnLocales) return
        drawnLocales = locales
        cloudScope.launch { homeWidgets?.redraw() }
    }

    /**
     * The app-wide instances (the settings load, logging, then the
     * core-library probe). Runs in `onCreate`, i.e. before the first activity, which
     * every consumer assumes.
     */
    private fun initAppInstances() {
        instance = this
        AppDirs.init(Path(filesDir.path))
        // Before anything writes: what a killed write left behind.
        AppDirs.filesDir.sweepTempFiles()
        Path(AppDirs.filesDir, SecretStore.TEMP_DIR).sweepTempFiles()
        SecretStore.cipherProvider = { KeystoreSecretCipher(SecretStore.KEY_ALIAS) }
        SyncStore.cipherProvider = { KeystoreSecretCipher(SyncStore.KEY_ALIAS) }
        PriceApiKey.builtInCoinGecko = BuildConfig.CG_API_KEY
        PriceApiKey.builtInCryptoCompare = BuildConfig.CC_API_KEY
        cloudSync = FirebaseCloudSync
        wipeHooks = AndroidWipeHooks(this)
        cloudAccount = FirebaseCloudAccount
        PdfText.extractor = AndroidPdfText
        homeWidgets = AndroidHomeWidgets(this)
        connectedSourcesPage = { ConnectedSourcesSection() }
        isDebugBuild = BuildConfig.DEBUG
        buildName = BuildConfig.BUILD_NAME
        if (BuildConfig.DEBUG) runPriceCheckNow = { PriceRefreshWorker.runOnceNow(this) }
        // Before the log: it reads its stored level and name, and a read waits for the load.
        AndroidPreferences.init(this)
        LocalData.load()
        // A slow start read the default above.
        PreferenceStore.whenLoaded(LocalData::load)
        // A widget drawn before that took privacy mode as off.
        PreferenceStore.whenLoadedLate { cloudScope.launch { homeWidgets?.redraw() } }
        FileLog.init()
        FileLog.i("App", "Build $buildName")
        CoreService.isInitialized // init core service companion to check for .so
    }

    /**
     * Before rethrowing, the full uncaught-exception stack is
     * written to the app log (`files/log/CDCsvParser.log`, tag "Crash") —
     * visible in the settings log view. The app still crashes
     * EXACTLY as before (the previous handler is called, default or not);
     * this only guarantees that the next crash on ANY device leaves the
     * exact stack in a pullable file, no logcat needed. Early-startup
     * crashes (before `FileLog.init` ran) land in logcat only — FileLog
     * degrades to logcat when not initialized, so this is safe either way.
     */
    private fun installCrashHook() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val out = StringWriter()
                throwable.printStackTrace(PrintWriter(out))
                FileLog.crash(
                    "Crash",
                    "uncaught on '${thread.name}': ${throwable.javaClass.name}: ${throwable.message}\n$out",
                )
            } catch (_: Throwable) {
                // Logging must never mask the crash, not even when it is out of memory.
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    companion object {
        /** The process-wide application instance (the `App.instance` context). */
        lateinit var instance: App
            private set

        /** File name of the retired Room database (never read since the core became the only model). */
        private const val LEGACY_DB_NAME = "my-database-name"

        /**
         * Removes the retired Room database, if an older install left it
         * behind: it is an unencrypted copy of the parsed financial data
         * that nothing reads any more. Idempotent (a missing file is a no-op).
         */
        fun deleteLegacyDatabase(context: Context): Boolean = context.deleteDatabase(LEGACY_DB_NAME)
    }
}
