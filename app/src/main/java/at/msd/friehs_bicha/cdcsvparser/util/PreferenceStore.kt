package at.msd.friehs_bicha.cdcsvparser.util

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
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

/**
 * The storage behind [PreferenceHelper]: the DataStore, its in-memory cache
 * (synchronous reads, async writes) and the one-shot legacy migration.
 */
internal object PreferenceStore {
    private const val LOAD_TIMEOUT_MS = 500L
    private const val DATASTORE_FILE = "settings.preferences_pb"

    private val Context.dataStore by preferencesDataStore(name = DATASTORE_FILE)

    private var dataStore: DataStore<Preferences>? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // The store writes in one lane: two writes of the same key (an import
    // records its model files as empty, then as the file) must commit in
    // call order - on the shared IO pool the empty one could land last and
    // survive a restart. Only writes run here (they never block a thread).
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val cache = HashMap<String, Any?>()

    // Keys written or removed before the stored values arrived (the readers
    // stop waiting after LOAD_TIMEOUT_MS): newer than the store's copy.
    private val writtenBeforeLoad = HashSet<String>()
    private val loadWaiters = ArrayList<() -> Unit>()
    private val cacheLock = Any()
    private val loadDone = AtomicBoolean(false)
    @Volatile
    private var loaded = CountDownLatch(1)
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
                emptyPreferences()
            }
            val migrated = HashMap<String, Any?>()
            prefs.asMap().forEach { (key, value) ->
                migrated[key.name] = value
            }
            // app_type is the only key that may exist under BOTH types in the
            // store (legacy int ordinal vs. name string); the string is the
            // newer format and wins.
            prefs[stringPreferencesKey(PreferenceHelper.TYPE_KEY)]?.let { migrated[PreferenceHelper.TYPE_KEY] = it }
            migrateLegacyPrefs(appContext, migrated)
            applyLoaded(migrated)
        }
    }

    /** Installs the stored values as the cache and releases the waiting readers. */
    internal fun applyLoaded(stored: Map<String, Any?>) {
        val waiters = synchronized(cacheLock) {
            val local = writtenBeforeLoad.associateWith { (it in cache) to cache[it] }
            cache.clear()
            cache.putAll(stored)
            local.forEach { (key, kept) ->
                val (present, value) = kept
                if (present) cache[key] = value else cache.remove(key)
            }
            writtenBeforeLoad.clear()
            loadDone.set(true)
            loadWaiters.toList().also { loadWaiters.clear() }
        }
        loaded.countDown()
        waiters.forEach { it() }
    }

    /**
     * Runs [block] once the stored values are in the cache: at once when
     * they are, else on the loading thread when they arrive. A reader that
     * timed out and took a default (privacy mode on a slow cold start)
     * reads again here.
     */
    fun whenLoaded(block: () -> Unit) {
        val runNow = synchronized(cacheLock) {
            if (!loadDone.get()) loadWaiters += block
            loadDone.get()
        }
        if (runNow) block()
    }

    /** Back to the not-loaded state with an empty cache (JVM tests). */
    internal fun resetForTest() {
        synchronized(cacheLock) {
            cache.clear()
            writtenBeforeLoad.clear()
            loadWaiters.clear()
        }
        loadDone.set(false)
        loaded = CountDownLatch(1)
    }

    /**
     * Copies legacy SharedPreferences values for keys the DataStore does
     * not hold yet. Int values that were stored as strings (and vice
     * versa) are normalized to Int where the key is known to be numeric.
     */
    private fun migrateLegacyPrefs(context: Context, target: HashMap<String, Any?>) {
        val legacy = try {
            context.getSharedPreferences(PreferenceHelper.PREFS_NAME, Context.MODE_PRIVATE)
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
                    target[key] = if (key == PreferenceHelper.TYPE_KEY && value.toIntOrNull() != null) {
                        value.toInt()
                    } else {
                        value
                    }
                }
                else -> { /* unsupported type: drop */ }
            }
        }
    }

    /**
     * Runs a settings write off the main thread in the store's own scope: a
     * screen's scope is cancelled when the user leaves it, which could drop
     * the write of a switch flipped just before.
     */
    fun saveInBackground(block: suspend () -> Unit) {
        scope.launch { block() }
    }

    fun awaitLoaded() {
        if (!loadDone.get()) {
            loaded.await(LOAD_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        }
    }

    fun cachedString(key: String): String? =
        synchronized(cacheLock) { cache[key] as? String }

    fun cachedInt(key: String): Int? =
        synchronized(cacheLock) { (cache[key] as? Int) ?: (cache[key] as? Long)?.toInt() }

    fun cachedBoolean(key: String): Boolean? =
        synchronized(cacheLock) { cache[key] as? Boolean }

    fun put(key: String, value: Any?) {
        synchronized(cacheLock) {
            cache[key] = value
            if (!loadDone.get()) writtenBeforeLoad += key
        }
    }

    fun persist(key: String, value: Any?) {
        val ds = dataStore ?: return
        writes.launch {
            try {
                ds.edit { prefs ->
                    when (value) {
                        is Boolean -> prefs[booleanPreferencesKey(key)] = value
                        is Int -> prefs[intPreferencesKey(key)] = value
                        is String -> {
                            if (key == PreferenceHelper.TYPE_KEY) {
                                // drop a legacy ordinal that survived migration
                                prefs.remove(intPreferencesKey(PreferenceHelper.TYPE_KEY))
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

    /** [value] under [key] once the stored values are in: the cache at once, the store async. */
    fun write(key: String, value: Any) {
        awaitLoaded()
        put(key, value)
        persist(key, value)
    }

    fun bool(key: String, default: Boolean): Boolean {
        awaitLoaded()
        return cachedBoolean(key) ?: default
    }

    fun str(key: String): String? {
        awaitLoaded()
        return cachedString(key)
    }

    /** Drops the string [key] from the cache and the store. */
    fun remove(key: String) {
        synchronized(cacheLock) {
            cache.remove(key)
            if (!loadDone.get()) writtenBeforeLoad += key
        }
        val ds = dataStore ?: return
        writes.launch {
            try {
                ds.edit { it.remove(stringPreferencesKey(key)) }
            } catch (e: Exception) {
                FileLog.e(TAG, "remove $key failed: $e")
            }
        }
    }

    /**
     * The boolean the store has COMMITTED for [key] (not the in-memory
     * cache, which a write updates first): the restart tests wait on it
     * before the process is killed. null = not written yet. Blocking.
     */
    fun committedBoolean(key: String): Boolean? = runBlocking {
        dataStore?.data?.first()?.get(booleanPreferencesKey(key))
    }

    /** Clears the store, the cache and the legacy SharedPreferences (see [PreferenceHelper.clearAllStored]). */
    fun clearAll(context: Context) {
        synchronized(cacheLock) { cache.clear() }
        val ds = dataStore ?: context.dataStore
        writes.launch {
            try {
                ds.edit { it.clear() }
                // The interface clear() is gone in API 37 - the only
                // reset left is the editor's.
                context.getSharedPreferences(PreferenceHelper.PREFS_NAME, Context.MODE_PRIVATE)
                    .edit().clear().apply()
            } catch (e: Exception) {
                FileLog.e(TAG, "clearAll failed: $e")
            }
        }
    }

    private const val TAG = "PreferenceStore"
}
