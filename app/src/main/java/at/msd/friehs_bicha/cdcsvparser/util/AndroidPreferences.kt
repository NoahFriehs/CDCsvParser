package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import androidx.datastore.preferences.preferencesDataStore

private val Context.dataStore by preferencesDataStore(
    name = PreferenceStore.DATASTORE_FILE,
    corruptionHandler = PreferenceStore.onCorruption,
)

/** The Android side of [PreferenceStore]: the DataStore file and the pre-DataStore SharedPreferences. */
object AndroidPreferences {

    /** Loads the store into the cache and migrates the legacy prefs once. Safe to call more than once. */
    fun init(context: Context) {
        val app = context.applicationContext
        PreferenceStore.init(app.dataStore, SharedPrefsLegacy(app))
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
     * defaults at once); the answer comes once the files are written,
     * true when nothing is left in them.
     */
    suspend fun clearAll(context: Context): Boolean {
        val app = context.applicationContext
        return PreferenceStore.clearAll(app.dataStore, SharedPrefsLegacy(app))
    }

    private class SharedPrefsLegacy(private val context: Context) : LegacyPrefs {
        private val prefs
            get() = context.getSharedPreferences(PreferenceHelper.PREFS_NAME, Context.MODE_PRIVATE)

        override fun values(): Map<String, Any?> = prefs.all

        // The interface clear() is gone in API 37 - the only reset left is the editor's.
        // commit: the wipe has to know whether the file was written.
        override fun clear(): Boolean = prefs.edit().clear().commit()
    }
}
