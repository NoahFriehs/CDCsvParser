package at.msd.friehs_bicha.cdcsvparser.util

import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job

/**
 * The storage behind [PreferenceHelper]: the DataStore, its in-memory cache
 * (synchronous reads, async writes) and the one-shot legacy migration. The
 * platform hands in the store and the legacy values ([AndroidPreferences]).
 */
object PreferenceStore {
    private const val LOAD_TIMEOUT_MS = 500L
    const val DATASTORE_FILE = "settings.preferences_pb"

    /**
     * Every platform creates its store with this: without it a file that
     * cannot be parsed fails each read AND each write from then on.
     */
    val onCorruption = ReplaceFileCorruptionHandler<Preferences> {
        FileLog.e(TAG, "The settings file was damaged: starting with fresh settings")
        emptyPreferences()
    }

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
    // The settings were cleared before the stored values arrived: those are the deleted ones.
    private var clearedBeforeLoad = false
    private val loadWaiters = ArrayList<() -> Unit>()
    private val cacheLock = SynchronizedObject()
    private val initLock = SynchronizedObject()
    private val loadDone = atomic(false)
    @Volatile
    private var loaded = CompletableDeferred<Unit>()
    private var initialized = false

    /**
     * Loads [ds] into the in-memory cache and migrates the [legacy] values
     * once. Safe to call more than once.
     */
    fun init(ds: DataStore<Preferences>, legacy: LegacyPrefs): Unit = synchronized(initLock) {
        if (initialized) return
        initialized = true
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
            migrateLegacyPrefs(legacy, migrated)
            applyLoaded(migrated)
        }
    }

    /** Installs the stored values as the cache and releases the waiting readers. */
    internal fun applyLoaded(stored: Map<String, Any?>) {
        val waiters = synchronized(cacheLock) {
            val local = writtenBeforeLoad.associateWith { (it in cache) to cache[it] }
            cache.clear()
            if (!clearedBeforeLoad) cache.putAll(stored)
            clearedBeforeLoad = false
            local.forEach { (key, kept) ->
                val (present, value) = kept
                if (present) cache[key] = value else cache.remove(key)
            }
            writtenBeforeLoad.clear()
            loadDone.value = true
            loadWaiters.toList().also { loadWaiters.clear() }
        }
        loaded.complete(Unit)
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
            if (!loadDone.value) loadWaiters += block
            loadDone.value
        }
        if (runNow) block()
    }

    /**
     * Runs [block] when the stored values arrive, if they are still on their
     * way: for what may have been drawn from the defaults meanwhile. Values
     * that are already in need no second draw.
     */
    fun whenLoadedLate(block: () -> Unit): Unit = synchronized(cacheLock) {
        if (!loadDone.value) loadWaiters += block
    }

    /** Runs [block] over [ds] in the place of the app's store (tests). */
    internal suspend fun withStoreForTest(ds: DataStore<Preferences>, block: suspend () -> Unit) {
        val before = dataStore
        dataStore = ds
        try {
            block()
        } finally {
            dataStore = before
        }
    }

    /** Back to the not-loaded state with an empty cache (JVM tests). */
    internal fun resetForTest() {
        synchronized(cacheLock) {
            cache.clear()
            writtenBeforeLoad.clear()
            clearedBeforeLoad = false
            loadWaiters.clear()
        }
        loadDone.value = false
        loaded = CompletableDeferred()
    }

    /**
     * Copies the legacy values for keys the DataStore does
     * not hold yet. Int values that were stored as strings (and vice
     * versa) are normalized to Int where the key is known to be numeric.
     */
    private fun migrateLegacyPrefs(legacy: LegacyPrefs, target: HashMap<String, Any?>) {
        val values = try {
            legacy.values()
        } catch (_: Exception) {
            return
        }
        for ((key, value) in values) {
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
        if (!loadDone.value) {
            runBlocking { withTimeoutOrNull(LOAD_TIMEOUT_MS) { loaded.await() } }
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
            if (!loadDone.value) writtenBeforeLoad += key
        }
    }

    /**
     * What the settings store says about the user's data (the model's files,
     * their types and mappings): for this session only while no data is kept.
     */
    private val dataKeys = listOf(
        PreferenceHelper.MODEL_FILES,
        PreferenceHelper.COMBINED_SELECTION,
        PreferenceHelper.FILE_TYPES,
        PreferenceHelper.FILE_PROFILES,
        PreferenceHelper.OPEN_PICK,
        PreferenceHelper.PARTIAL_IMPORT_FILES,
        PreferenceHelper.IS_APPMODEL_SAVED_LOCAL,
    )

    /** Drops [dataKeys] from the store; this session goes on with the cached values. */
    internal suspend fun dropStoredData() {
        val ds = dataStore ?: return
        // In the write lane: a write queued before the switch must not land after this.
        writes.launch {
            try {
                ds.editPatiently { prefs -> dataKeys.forEach { prefs.remove(stringPreferencesKey(it)) } }
            } catch (e: Exception) {
                FileLog.e(TAG, "dropping the stored file names failed: $e")
            }
        }.join()
    }

    /** Stores this session's [dataKeys] (data is kept again). */
    internal fun storeSessionData() = dataKeys.forEach { key ->
        val value = synchronized(cacheLock) { cache[key] }
        if (value != null) persist(key, value)
    }

    fun persist(key: String, value: Any?) {
        if (!LocalData.keeps && key in dataKeys) return
        val ds = dataStore ?: return
        writes.launch {
            try {
                ds.editPatiently { prefs ->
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

    /** The stored values of [keys] that were ever set. */
    internal fun values(keys: Collection<String>): Map<String, Any> {
        awaitLoaded()
        return synchronized(cacheLock) { keys.mapNotNull { key -> cache[key]?.let { key to it } }.toMap() }
    }

    /** Sets every key of [values] (null = back to "never set") in one write; the job ends when it is on the disk. */
    fun replace(values: Map<String, Any?>): Job {
        awaitLoaded()
        synchronized(cacheLock) {
            values.forEach { (key, value) ->
                if (value == null) cache.remove(key) else cache[key] = value
                if (!loadDone.value) writtenBeforeLoad += key
            }
        }
        val ds = dataStore
        return writes.launch {
            if (ds == null) return@launch
            try {
                ds.editPatiently { prefs ->
                    // A key can sit there under another type: the old value goes either way.
                    prefs.asMap().keys.filter { it.name in values }.forEach { prefs.remove(it) }
                    values.forEach { (key, value) ->
                        when (value) {
                            is Boolean -> prefs[booleanPreferencesKey(key)] = value
                            is Int -> prefs[intPreferencesKey(key)] = value
                            is String -> prefs[stringPreferencesKey(key)] = value
                        }
                    }
                }
            } catch (e: Exception) {
                FileLog.e(TAG, "replacing ${values.size} settings failed: $e")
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
            if (!loadDone.value) writtenBeforeLoad += key
        }
        val ds = dataStore ?: return
        writes.launch {
            try {
                ds.editPatiently { it.remove(stringPreferencesKey(key)) }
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

    /**
     * Clears the store ([ds] until [init] ran), the cache and the [legacy]
     * values (see `AndroidPreferences.clearAll`). Answers once that is
     * written; false = the store or the legacy values are still there.
     */
    suspend fun clearAll(ds: DataStore<Preferences>, legacy: LegacyPrefs): Boolean {
        synchronized(cacheLock) {
            cache.clear()
            if (!loadDone.value) {
                writtenBeforeLoad.clear()
                clearedBeforeLoad = true
            }
        }
        val store = dataStore ?: ds
        // In the write lane: a write queued before the wipe must not land after it.
        return writes.async {
            val storeCleared = cleared("the settings") {
                store.editPatiently { it.clear() }
                true
            }
            // On its own: the one failing must not leave the other behind.
            val legacyCleared = cleared("the legacy settings") { legacy.clear() }
            storeCleared && legacyCleared
        }.await()
    }

    private suspend fun cleared(what: String, clear: suspend () -> Boolean): Boolean = try {
        clear()
    } catch (e: Exception) {
        FileLog.e(TAG, "clearing $what failed: $e")
        false
    }

    /** On Windows another program can hold the file for a moment, and nothing would write the value again. */
    private suspend fun DataStore<Preferences>.editPatiently(change: suspend (MutablePreferences) -> Unit) {
        var attempt = 1
        while (true) {
            try {
                edit(change)
                return
            } catch (e: IOException) {
                if (attempt++ > EDIT_TRIES) throw e
                delay(EDIT_WAIT_MS)
            }
        }
    }

    private const val EDIT_TRIES = 5
    private const val EDIT_WAIT_MS = 200L
    private const val TAG = "PreferenceStore"
}

/** The settings of the app's pre-DataStore storage: read once for the migration, cleared with the store. */
interface LegacyPrefs {
    fun values(): Map<String, Any?>

    /** true when nothing is left. */
    fun clear(): Boolean
}
