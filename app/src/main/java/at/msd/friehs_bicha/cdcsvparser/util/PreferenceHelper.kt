package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.preferencesDataStore
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.general.ImportNotes
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.io.File

/**
 * App settings facade.
 *
 * Backed by Jetpack DataStore (Preferences) instead of SharedPreferences
 * (Phase 3.3). DataStore is asynchronous, but this codebase reads settings
 * synchronously in several constructors and in `FileLog.init`, so the
 * facade keeps the exact same synchronous API and fronts the store with an
 * in-memory cache:
 *
 * - [init] (called from `App.onCreate`) loads the store once and migrates
 *   the legacy `settings_prefs` SharedPreferences into it.
 * - getters read the cache (bounded [LOAD_TIMEOUT_MS] wait until the first
 *   load finishes; the store is a few-kilobyte protobuf, so this is
 *   sub-millisecond in practice).
 * - setters update the cache immediately and persist asynchronously.
 *
 * If the store file is corrupt, it is replaced (fresh defaults) rather than
 * blocking the app; the legacy SP migration only fills keys the store does
 * not hold yet, so a second upgrade never overwrites a newer value.
 */
object PreferenceHelper {
    const val PREFS_NAME = "settings_prefs"
    const val TYPE_KEY = "app_type"
    const val USE_STRICT_TYPE_KEY = "use_strict_app_type"
    const val IS_DATA_LOCAL = "is_data_local"
    const val IS_APPMODEL_SAVED_LOCAL = "is_appmodel_saved_local"
    const val FAST_START_ENABLED = "fast_start_enabled"
    const val LOG_FILENAME = "LOG_FILENAME"
    const val CHART_BENCHMARK = "chart_benchmark"
    const val CHART_INTERVAL = "chart_interval"
    const val CHART_PART = "chart_part"
    const val WRAPUP_HIDE_SMALL = "wrapup_hide_small"
    const val WRAPUP_MIN_PERCENT = "wrapup_min_percent"
    const val PRIVACY_MODE = "privacy_mode"
    const val SECURE_SCREENS = "secure_screens"
    const val DISPLAY_CURRENCY = "display_currency"
    const val MAX_LOG_LEVEL = "MAX_LOG_LEVEL"
    const val IS_FIRST_START = "IS_FIRST_START"
    // User-supplied price API keys (Settings -> API keys).
    const val CG_API_KEY = "cg_api_key"
    const val CC_API_KEY = "cc_api_key"
    const val LLM_PROVIDER = "llm_provider"
    const val LLM_BASE_URL = "llm_base_url"
    const val LLM_MODEL = "llm_model"
    const val LLM_API_KEY = "llm_api_key"
    // Cloud document encryption (Settings -> Cloud backup): the key model
    // ("keystore" | "password", default keystore) and the password that
    // derives the key in password mode.
    const val CLOUD_KEY_MODEL = "cloud_key_model"
    const val CLOUD_PASSWORD = "cloud_password"
    // One-shot flag of the post-update start-up check (the legacy
    // plaintext document re-encryption); set only after the document
    // was seen and handled.
    const val CLOUD_MIGRATION_COMPLETED = "cloud_migration_completed"
    // The combined (multi-file) view: the history file names the live core
    // model was built from (comma-joined, "" = no combined view).
    const val COMBINED_SELECTION = "combined_selection"
    const val MODEL_FILES = "model_files"
    const val FILE_TYPES = "file_types"
    // The "partially imported" history marker: file names whose IMPORT
    // PARSE was cut by the hard parse budget (JSON array of names; see
    // ImportNotes). Additive per-file signal - deleting a file just
    // prunes the read (the dialog intersects with the files on disk).
    const val PARTIAL_IMPORT_FILES = "partial_import_files"
    // The Main summary delta chip: which previous point the headline is
    // compared against (true = 30 days ago, default false = 24 hours).
    const val DELTA_BASIS_30D = "delta_basis_30d"
    const val ALLOCATION_EXPANDED = "allocation_expanded"

    private const val LOAD_TIMEOUT_MS = 500L
    private const val DATASTORE_FILE = "settings.preferences_pb"

    private val Context.dataStore by preferencesDataStore(name = DATASTORE_FILE)

    private var dataStore: DataStore<androidx.datastore.preferences.core.Preferences>? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cache = HashMap<String, Any?>()
    private val cacheLock = Any()
    private val loadDone = AtomicBoolean(false)
    private val loaded = CountDownLatch(1)
    private var initialized = false

    /**
     * Loads the DataStore into the in-memory cache and migrates the legacy
     * SharedPreferences once. Safe to call more than once.
     */
    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appContext = context.applicationContext
        val ds = appContext.dataStore
        dataStore = ds
        scope.launch {
            val prefs = try {
                ds.data.first()
            } catch (_: Exception) {
                androidx.datastore.preferences.core.emptyPreferences()
            }
            val migrated = HashMap<String, Any?>()
            prefs.asMap().forEach { (key, value) ->
                migrated[key.name] = value
            }
            // app_type is the only key that may exist under BOTH types in the
            // store (legacy int ordinal vs. name string); the string is the
            // newer format and wins.
            prefs[stringPreferencesKey(TYPE_KEY)]?.let { migrated[TYPE_KEY] = it }
            migrateLegacyPrefs(appContext, migrated)
            synchronized(cacheLock) {
                cache.clear()
                cache.putAll(migrated)
            }
            loadDone.set(true)
            loaded.countDown()
        }
    }

    /**
     * Copies legacy SharedPreferences values for keys the DataStore does
     * not hold yet. Int values that were stored as strings (and vice
     * versa) are normalized to Int where the key is known to be numeric.
     */
    private fun migrateLegacyPrefs(context: Context, target: HashMap<String, Any?>) {
        val legacy = try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Exception) {
            return
        }
        for ((key, value) in legacy.all) {
            if (target.containsKey(key)) continue
            when (value) {
                is Boolean -> target[key] = value
                is Int -> target[key] = value
                is Long -> target[key] = value.toInt()
                is Float -> target[key] = value.toLong()
                is String -> {
                    // `app_type` stored the pre-name ordinal as an int under
                    // the same key; keep it as an int so getSelectedType's
                    // fallback can still read it.
                    target[key] = if (key == TYPE_KEY && value.toIntOrNull() != null) {
                        value.toInt()
                    } else {
                        value
                    }
                }
                else -> { /* unsupported type: drop */ }
            }
        }
    }

    private fun awaitLoaded() {
        if (!loadDone.get()) {
            loaded.await(LOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
    }

    private fun cachedString(key: String): String? =
        synchronized(cacheLock) { cache[key] as? String }

    private fun cachedInt(key: String): Int? =
        synchronized(cacheLock) { (cache[key] as? Int) ?: (cache[key] as? Long)?.toInt() }

    private fun cachedBoolean(key: String): Boolean? =
        synchronized(cacheLock) { cache[key] as? Boolean }

    private fun put(key: String, value: Any?) {
        synchronized(cacheLock) { cache[key] = value }
    }

    private fun persist(key: String, value: Any?) {
        val ds = dataStore ?: return
        scope.launch {
            try {
                ds.edit { prefs ->
                    when (value) {
                        is Boolean -> prefs[booleanPreferencesKey(key)] = value
                        is Int -> prefs[intPreferencesKey(key)] = value
                        is String -> {
                            if (key == TYPE_KEY) {
                                // drop a legacy ordinal that survived migration
                                prefs.remove(intPreferencesKey(TYPE_KEY))
                            }
                            prefs[stringPreferencesKey(key)] = value
                        }
                        else -> Unit
                    }
                }
            } catch (e: Exception) {
                FileLog.e(TAG, "persist $key failed: $e")
            }
        }
    }

    // ------------------------------------------------------------------
    // Public API (identical signatures to the SharedPreferences version)
    // ------------------------------------------------------------------

    /**
     * Returns the selected app type.
     *
     * The type is persisted by name (stable across enum re-orderings).
     * Installs from before that change stored the ordinal under the same
     * key, so the integer value is still honored as a fallback.
     */
    fun getSelectedType(context: Context): AppType {
        awaitLoaded()
        val name = cachedString(TYPE_KEY)
        if (name != null) {
            return AppType.values().firstOrNull { it.name == name } ?: AppType.CdCsvParser
        }
        val legacyOrdinal = cachedInt(TYPE_KEY) ?: -1
        return AppType.values().getOrElse(legacyOrdinal) { AppType.CdCsvParser }
    }

    /**
     * returns if the strict type is used
     *
     * @param context the context
     * @return if the strict type is used
     */
    fun getUseStrictType(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(USE_STRICT_TYPE_KEY) ?: false
    }

    /**
     * sets the selected app type
     *
     * @param context the context
     * @param type the selected app type
     */
    fun setSelectedType(context: Context, type: AppType) {
        awaitLoaded()
        put(TYPE_KEY, type.name)
        persist(TYPE_KEY, type.name)
    }

    /**
     * sets if the strict type is used
     *
     * @param context the context
     * @param useStrictType if the strict type is used
     */
    fun setUseStrictType(context: Context, useStrictType: Boolean) {
        awaitLoaded()
        put(USE_STRICT_TYPE_KEY, useStrictType)
        persist(USE_STRICT_TYPE_KEY, useStrictType)
    }

    /**
     * sets if the app model is saved locally
     *
     * @param context the context
     * @param isAppModelSavedLocal if the app model is saved locally
     */
    fun setIsAppModelSavedLocal(context: Context, isAppModelSavedLocal: Boolean) {
        awaitLoaded()
        put(IS_APPMODEL_SAVED_LOCAL, isAppModelSavedLocal)
        persist(IS_APPMODEL_SAVED_LOCAL, isAppModelSavedLocal)
    }

    /**
     * returns if the app model is saved locally
     *
     * @param context the context
     * @return if the app model is saved locally
     */
    fun getIsAppModelSavedLocal(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(IS_APPMODEL_SAVED_LOCAL) ?: false
    }

    /**
     * sets if the data is to be stored local
     *
     * @param context the context
     * @param isDataLocal if the data is local
     */
    fun setIsDataLocal(context: Context, isDataLocal: Boolean) {
        awaitLoaded()
        put(IS_DATA_LOCAL, isDataLocal)
        persist(IS_DATA_LOCAL, isDataLocal)
    }

    /**
     * returns if the data is to be stored local
     *
     * @param context the context
     * @return the data is local
     */
    fun getIsDataLocal(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(IS_DATA_LOCAL) ?: false
    }

    /**
     * sets if the fast start is enabled
     *
     * @param context the context
     * @param fastStartEnabled if the fast start is enabled
     */
    fun setFastStartEnabled(context: Context, fastStartEnabled: Boolean) {
        awaitLoaded()
        put(FAST_START_ENABLED, fastStartEnabled)
        persist(FAST_START_ENABLED, fastStartEnabled)
    }

    /**
     * The boolean the store has COMMITTED for [key] (not the in-memory
     * cache, which a write updates first): the restart tests wait on it
     * before the process is killed. null = not written yet. Blocking.
     */
    fun committedBoolean(key: String): Boolean? = runBlocking {
        dataStore?.data?.first()?.get(booleanPreferencesKey(key))
    }

    /**
     * returns if the fast start is enabled
     *
     * @param context the context
     * @return if the fast start is enabled
     */
    fun getFastStartEnabled(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(FAST_START_ENABLED) ?: false
    }

    /**
     * sets the Main summary delta basis (true = 30 days ago, false = 24 hours)
     *
     * @param context the context
     * @param thirtyDays if the 30-day basis is active
     */
    fun setDeltaBasis30d(context: Context, thirtyDays: Boolean) {
        awaitLoaded()
        put(DELTA_BASIS_30D, thirtyDays)
        persist(DELTA_BASIS_30D, thirtyDays)
    }

    /**
     * returns the Main summary delta basis (false = the 24 h default)
     *
     * @param context the context
     * @return if the 30-day basis is active
     */
    fun getDeltaBasis30d(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(DELTA_BASIS_30D) ?: false
    }

    /** The wallet tab's allocation donut is unfolded (default: folded). */
    fun setAllocationExpanded(context: Context, expanded: Boolean) {
        awaitLoaded()
        put(ALLOCATION_EXPANDED, expanded)
        persist(ALLOCATION_EXPANDED, expanded)
    }

    fun getAllocationExpanded(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(ALLOCATION_EXPANDED) ?: false
    }

    /** The value chart's benchmark symbol ("" = none). */
    fun getChartBenchmark(context: Context): String {
        awaitLoaded()
        return cachedString(CHART_BENCHMARK) ?: ""
    }

    fun setChartBenchmark(context: Context, symbol: String) {
        awaitLoaded()
        put(CHART_BENCHMARK, symbol)
        persist(CHART_BENCHMARK, symbol)
    }

    /** The main chart's interval (a TimeFrame name); null = never picked. */
    fun getChartInterval(context: Context): String? {
        awaitLoaded()
        return cachedString(CHART_INTERVAL)
    }

    fun setChartInterval(context: Context, name: String) {
        awaitLoaded()
        put(CHART_INTERVAL, name)
        persist(CHART_INTERVAL, name)
    }

    /** The part the main chart sums (a ChartPart name; "" = all). */
    fun getChartPart(context: Context): String {
        awaitLoaded()
        return cachedString(CHART_PART) ?: ""
    }

    fun setChartPart(context: Context, part: String) {
        awaitLoaded()
        put(CHART_PART, part)
        persist(CHART_PART, part)
    }

    /** Privacy mode: amounts and quantities masked on screen (default off). */
    fun getPrivacyMode(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(PRIVACY_MODE) ?: false
    }

    fun setPrivacyMode(context: Context, on: Boolean) {
        awaitLoaded()
        put(PRIVACY_MODE, on)
        persist(PRIVACY_MODE, on)
    }

    /** Screen protection on Overview and Net worth (default on). */
    fun getSecureScreens(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(SECURE_SCREENS) ?: true
    }

    fun setSecureScreens(context: Context, on: Boolean) {
        awaitLoaded()
        put(SECURE_SCREENS, on)
        persist(SECURE_SCREENS, on)
    }

    /** The wrap-up hides movers below [getWrapUpMinPercent] of the portfolio (default on). */
    fun getWrapUpHideSmall(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(WRAPUP_HIDE_SMALL) ?: true
    }

    fun setWrapUpHideSmall(context: Context, hide: Boolean) {
        awaitLoaded()
        put(WRAPUP_HIDE_SMALL, hide)
        persist(WRAPUP_HIDE_SMALL, hide)
    }

    /** The wrap-up's mover threshold as typed, in percent (default "1"). */
    fun getWrapUpMinPercent(context: Context): String {
        awaitLoaded()
        return cachedString(WRAPUP_MIN_PERCENT) ?: "1"
    }

    fun setWrapUpMinPercent(context: Context, percent: String) {
        awaitLoaded()
        put(WRAPUP_MIN_PERCENT, percent)
        persist(WRAPUP_MIN_PERCENT, percent)
    }

    /** The currency amounts are shown in (ISO code; "EUR" = the core's own). */
    fun getDisplayCurrency(context: Context): String {
        awaitLoaded()
        return cachedString(DISPLAY_CURRENCY) ?: "EUR"
    }

    fun setDisplayCurrency(context: Context, code: String) {
        awaitLoaded()
        put(DISPLAY_CURRENCY, code)
        persist(DISPLAY_CURRENCY, code)
    }

    /**
     * sets the log filename
     *
     * @param context the context
     * @param logFilename the log filename
     */
    fun setLogFilename(context: Context, logFilename: String) {
        awaitLoaded()
        put(LOG_FILENAME, logFilename)
        persist(LOG_FILENAME, logFilename)
    }

    /**
     * returns the log filename
     *
     * @param context the context
     * @return the log filename
     */
    fun getLogFilename(context: Context): String {
        awaitLoaded()
        return cachedString(LOG_FILENAME) ?: "log/CDCsvParser.log"
    }

    /**
     * sets the max log level
     *
     * @param context the context
     * @param maxLogLevel the max log level
     */
    fun setMaxLogLevel(context: Context, maxLogLevel: Int) {
        awaitLoaded()
        put(MAX_LOG_LEVEL, maxLogLevel)
        persist(MAX_LOG_LEVEL, maxLogLevel)
    }

    /**
     * returns the max log level
     *
     * @param context the context
     * @return the max log level
     */
    fun getMaxLogLevel(context: Context): Int {
        awaitLoaded()
        return cachedInt(MAX_LOG_LEVEL) ?: Log.DEBUG
    }

    /**
     * sets if the app is started for the first time
     *
     * @param context the context
     * @param isFirstStart if the app is started for the first time
     */
    fun setIsFirstStart(context: Context, isFirstStart: Boolean) {
        awaitLoaded()
        put(IS_FIRST_START, isFirstStart)
        persist(IS_FIRST_START, isFirstStart)
    }

    /**
     * returns if the app is started for the first time
     *
     * @param context the context
     * @return if the app is started for the first time
     */
    fun getIsFirstStart(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(IS_FIRST_START) ?: true
    }

    /**
     * sets the user-supplied CoinGecko API key (blank = unset,
     * the provider falls back to the build-time key / keyless).
     */
    fun setCoinGeckoApiKey(context: Context, apiKey: String) {
        awaitLoaded()
        put(CG_API_KEY, apiKey)
        persist(CG_API_KEY, apiKey)
    }

    /** Returns the user-supplied CoinGecko API key ("" = unset). */
    fun getCoinGeckoApiKey(context: Context): String {
        awaitLoaded()
        return cachedString(CG_API_KEY).orEmpty()
    }

    /**
     * sets the user-supplied CryptoCompare API key (blank =
     * unset, the deep source is then disabled).
     */
    fun setCryptoCompareApiKey(context: Context, apiKey: String) {
        awaitLoaded()
        put(CC_API_KEY, apiKey)
        persist(CC_API_KEY, apiKey)
    }

    /** Returns the user-supplied CryptoCompare API key ("" = unset). */
    fun getCryptoCompareApiKey(context: Context): String {
        awaitLoaded()
        return cachedString(CC_API_KEY).orEmpty()
    }

    /** The wrap-up summary's model provider; null = the summary is off. */
    fun getLlmProvider(context: Context): LlmSummary.Provider? {
        awaitLoaded()
        return cachedString(LLM_PROVIDER)?.let { name -> LlmSummary.Provider.entries.firstOrNull { it.name == name } }
    }

    fun setLlmProvider(context: Context, provider: LlmSummary.Provider?) {
        awaitLoaded()
        val value = provider?.name.orEmpty()
        put(LLM_PROVIDER, value)
        persist(LLM_PROVIDER, value)
    }

    fun getLlmBaseUrl(context: Context): String {
        awaitLoaded()
        return cachedString(LLM_BASE_URL).orEmpty()
    }

    fun setLlmBaseUrl(context: Context, url: String) {
        awaitLoaded()
        put(LLM_BASE_URL, url)
        persist(LLM_BASE_URL, url)
    }

    fun getLlmModel(context: Context): String {
        awaitLoaded()
        return cachedString(LLM_MODEL).orEmpty()
    }

    fun setLlmModel(context: Context, model: String) {
        awaitLoaded()
        put(LLM_MODEL, model)
        persist(LLM_MODEL, model)
    }

    /** The key for the summary endpoint ("" = none; a local server may need none). */
    fun getLlmApiKey(context: Context): String {
        awaitLoaded()
        return cachedString(LLM_API_KEY).orEmpty()
    }

    fun setLlmApiKey(context: Context, apiKey: String) {
        awaitLoaded()
        put(LLM_API_KEY, apiKey)
        persist(LLM_API_KEY, apiKey)
    }

    /**
     * Returns the key model for the cloud documents ("keystore" or
     * "password"); anything else (incl. unset) reads as the default,
     * the device-bound keystore model.
     */
    fun getCloudKeyModel(context: Context): String {
        awaitLoaded()
        return if (cachedString(CLOUD_KEY_MODEL) == CoreCipher.KEY_MODEL_PASSWORD) {
            CoreCipher.KEY_MODEL_PASSWORD
        } else {
            CoreCipher.KEY_MODEL_KEYSTORE
        }
    }

    /** Sets the key model for the cloud documents. */
    fun setCloudKeyModel(context: Context, keyModel: String) {
        awaitLoaded()
        put(CLOUD_KEY_MODEL, keyModel)
        persist(CLOUD_KEY_MODEL, keyModel)
    }

    /** Returns the cloud password in password mode ("" = unset). */
    fun getCloudPassword(context: Context): String {
        awaitLoaded()
        return cachedString(CLOUD_PASSWORD).orEmpty()
    }

    /**
     * Sets the cloud password (an empty string clears it). Written only
     * from the settings entry, which exists solely in password mode.
     */
    fun setCloudPassword(context: Context, password: String) {
        awaitLoaded()
        put(CLOUD_PASSWORD, password)
        persist(CLOUD_PASSWORD, password)
    }

    /**
     * Whether the one-shot post-update cloud migration already ran. The
     * flag is only set after the cloud document was seen and handled
     * (signed-out starts and failed fetches keep it unset, so the check
     * retries on the next launch).
     */
    fun getCloudMigrationCompleted(context: Context): Boolean {
        awaitLoaded()
        return cachedBoolean(CLOUD_MIGRATION_COMPLETED) == true
    }

    /** Marks the one-shot cloud migration as done. */
    fun setCloudMigrationCompleted(context: Context) {
        awaitLoaded()
        put(CLOUD_MIGRATION_COMPLETED, true)
        persist(CLOUD_MIGRATION_COMPLETED, true)
    }

    /**
     * The history file names of the persisted combined view (empty =
     * the live model is a plain single file, not a union). Normalized:
     * the store value is comma-joined and re-normalized on every read,
     * so a stale or corrupted value degrades to a smaller selection,
     * never a pipeline error.
     */
    /**
     * The history files the live model was built from (one for a plain
     * import, several for a combined one; empty = not from history files,
     * e.g. a cloud restore). The next import keeps the files of the other
     * part (see ImportComposition) and the fast-start rebuild re-parses them.
     */
    fun getModelFiles(context: Context): List<String> {
        awaitLoaded()
        return cachedString(MODEL_FILES).orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun setModelFiles(context: Context, fileNames: List<String>) {
        awaitLoaded()
        val value = fileNames.distinct().joinToString(",")
        put(MODEL_FILES, value)
        persist(MODEL_FILES, value)
    }

    /** The type the user picked for a file whose content did not decide it; null = none picked. */
    fun getFileType(context: Context, fileName: String): AppType? {
        awaitLoaded()
        return fileTypes()[fileName]
    }

    fun setFileType(context: Context, fileName: String, type: AppType) {
        awaitLoaded()
        val value = (fileTypes() + (fileName to type)).entries.joinToString(",") { "${it.key}=${it.value.name}" }
        put(FILE_TYPES, value)
        persist(FILE_TYPES, value)
    }

    private fun fileTypes(): Map<String, AppType> =
        cachedString(FILE_TYPES).orEmpty().split(',').mapNotNull { entry ->
            val name = entry.substringBefore('=', "")
            val type = AppType.safeFromName(entry.substringAfter('=', ""))
            if (name.isEmpty() || type == null) null else name to type
        }.toMap()

    fun getCombinedSelection(context: Context): List<String> {
        awaitLoaded()
        return HistoryFileUtil.normalizeCombinedSelection(
            cachedString(COMBINED_SELECTION).orEmpty().split(',')
        )
    }

    /**
     * Persists the combined selection (empty = clear it). Written by the
     * import pipeline: set on a successful combined import, cleared by
     * every plain re-import / restore that REPLACES the model.
     */
    fun setCombinedSelection(context: Context, fileNames: List<String>) {
        awaitLoaded()
        val value = HistoryFileUtil.normalizeCombinedSelection(fileNames).joinToString(",")
        put(COMBINED_SELECTION, value)
        persist(COMBINED_SELECTION, value)
    }

    /**
     * The history file names whose import parse was cut by the parse
     * budget (empty = every import landed whole). Read by the history
     * list to mark the affected rows; the caller intersects with the
     * files actually on disk (a removed file's entry is stale).
     */
    fun getPartialImportedFiles(context: Context): Set<String> {
        awaitLoaded()
        return ImportNotes.loadPartialImported(cachedString(PARTIAL_IMPORT_FILES))
    }

    /**
     * Marks [fileNames] as partially imported. Written by the import
     * pipeline on the cpp-core thread right after the cut state is read
     * (the flag merge is one cache read + one async persist - never a
     * block on that thread).
     */
    fun recordPartialImport(context: Context, fileNames: Collection<String>) {
        awaitLoaded()
        if (fileNames.isEmpty()) return
        val value = ImportNotes.mergePartialImported(cachedString(PARTIAL_IMPORT_FILES), fileNames)
        if (value == cachedString(PARTIAL_IMPORT_FILES)) return
        put(PARTIAL_IMPORT_FILES, value)
        persist(PARTIAL_IMPORT_FILES, value)
    }

    /**
     * Removes [fileNames] from the partially-imported marker. A file of
     * the same name re-imported WITHOUT a cut is now whole in the model
     * (the "entry updated" flow), so its chip goes with the re-import or
     * it would mark a complete file as partial. Same threading contract
     * as [recordPartialImport].
     */
    fun clearPartialImport(context: Context, fileNames: Collection<String>) {
        awaitLoaded()
        if (fileNames.isEmpty()) return
        val value = ImportNotes.removePartialImported(cachedString(PARTIAL_IMPORT_FILES), fileNames)
        if (value == cachedString(PARTIAL_IMPORT_FILES)) return
        put(PARTIAL_IMPORT_FILES, value)
        persist(PARTIAL_IMPORT_FILES, value)
    }

    /**
     * Clears ALL stored settings: the DataStore store AND the
     * in-process cache. Both are required - the facade reads from the
     * cache, so clearing only the store would keep the pre-clear values
     * alive for the rest of the process lifetime. The legacy
     * `settings_prefs` SharedPreferences are cleared too, so the
     * one-shot migration can never resurrect an old key into the
     * freshly emptied store.
     *
     * The in-memory reset is synchronous (the next getter read sees
     * defaults at once); the store file itself is cleared on the
     * facade's IO lane, like every other write here.
     */
    fun clearAllStored(context: Context) {
        synchronized(cacheLock) { cache.clear() }
        val ds = dataStore ?: context.dataStore
        scope.launch {
            try {
                ds.edit { it.clear() }
                // The interface clear() is gone in API 37 - the only
                // reset left is the editor's.
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().clear().apply()
            } catch (e: Exception) {
                FileLog.e(TAG, "clearAllStored failed: $e")
            }
        }
    }

    private const val TAG = "PreferenceHelper"
}
