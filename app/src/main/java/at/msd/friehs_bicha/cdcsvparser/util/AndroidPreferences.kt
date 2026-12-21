package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import androidx.core.content.edit
import androidx.datastore.preferences.preferencesDataStore

private val Context.dataStore by preferencesDataStore(name = PreferenceStore.DATASTORE_FILE)

/** The Android side of [PreferenceStore]: the DataStore file and the pre-DataStore SharedPreferences. */
internal object AndroidPreferences {

    fun init(context: Context) {
        val app = context.applicationContext
        PreferenceStore.init(app.dataStore, SharedPrefsLegacy(app))
    }

    fun clearAll(context: Context) {
        val app = context.applicationContext
        PreferenceStore.clearAll(app.dataStore, SharedPrefsLegacy(app))
    }

    private class SharedPrefsLegacy(private val context: Context) : LegacyPrefs {
        private val prefs
            get() = context.getSharedPreferences(PreferenceHelper.PREFS_NAME, Context.MODE_PRIVATE)

        override fun values(): Map<String, Any?> = prefs.all

        // The interface clear() is gone in API 37 - the only reset left is the editor's.
        override fun clear() = prefs.edit { clear() }
    }
}
