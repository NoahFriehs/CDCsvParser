package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context

/**
 * The settings' key names and the store-wide calls; the values are read
 * and written through the domain objects ([AppTypePrefs], [StartupPrefs],
 * [UiPrefs], [LogPrefs], [ServicePrefs], [ImportPrefs]).
 *
 * Backed by Jetpack DataStore (Preferences). DataStore is asynchronous,
 * but this codebase reads settings synchronously in several constructors
 * and in `FileLog.init`, so the reads stay synchronous, fronted by an
 * in-memory cache:
 *
 * - [init] (called from `App.onCreate`) loads the store once and migrates
 *   the legacy `settings_prefs` SharedPreferences into it.
 * - getters read the cache (bounded wait ([PreferenceStore]) until the first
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
    const val ASSISTANT_CONSENT_HOST = "assistant_consent_host"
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
    const val RAISE_ALERTS = "raise_alerts"

    /** Loads the store into the cache and migrates the legacy prefs once. Safe to call more than once. */
    fun init(context: Context) = AndroidPreferences.init(context)

    /** Runs [block] once the stored settings are loaded (at once when they are). */
    fun whenLoaded(block: () -> Unit) = PreferenceStore.whenLoaded(block)

    /**
     * The boolean the store has COMMITTED for [key] (not the in-memory
     * cache, which a write updates first): the restart tests wait on it
     * before the process is killed. null = not written yet. Blocking.
     */
    fun committedBoolean(key: String): Boolean? = PreferenceStore.committedBoolean(key)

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
        AndroidPreferences.clearAll(context)
        SecretStore.clear()
    }
}
