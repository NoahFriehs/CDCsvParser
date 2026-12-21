package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

/**
 * A map several threads read and write: one lock around a [HashMap].
 * Iteration ([keys], [values], [forEach]) works on a snapshot, so a
 * writer never breaks a running loop.
 */
class ConcurrentMap<K, V> {
    private val lock = SynchronizedObject()
    private val map = HashMap<K, V>()

    operator fun get(key: K): V? = synchronized(lock) { map[key] }

    operator fun set(key: K, value: V) {
        synchronized(lock) { map[key] = value }
    }

    /** Stores [value] and returns the previous one. */
    fun put(key: K, value: V): V? = synchronized(lock) { map.put(key, value) }

    fun remove(key: K): V? = synchronized(lock) { map.remove(key) }

    /** Removes [key] only while it still maps to [value]. */
    fun remove(key: K, value: V): Boolean = synchronized(lock) {
        if (map.containsKey(key) && map[key] == value) {
            map.remove(key)
            true
        } else {
            false
        }
    }

    fun containsKey(key: K): Boolean = synchronized(lock) { map.containsKey(key) }

    fun clear() {
        synchronized(lock) { map.clear() }
    }

    /**
     * The value of [key], or [compute]'s stored result. [compute] runs
     * outside the lock; when two callers race, the first stored value wins
     * and both get it.
     */
    fun getOrPut(key: K, compute: () -> V): V {
        get(key)?.let { return it }
        val computed = compute()
        return synchronized(lock) {
            @Suppress("UNCHECKED_CAST")
            if (map.containsKey(key)) map[key] as V else computed.also { map[key] = it }
        }
    }

    val keys: List<K> get() = synchronized(lock) { map.keys.toList() }

    val values: List<V> get() = synchronized(lock) { map.values.toList() }

    fun snapshot(): Map<K, V> = synchronized(lock) { HashMap(map) }

    fun forEach(action: (Map.Entry<K, V>) -> Unit) = snapshot().forEach(action)
}

/** A set several threads add to and read: one lock around a [HashSet]. */
class ConcurrentSet<T> {
    private val lock = SynchronizedObject()
    private val set = HashSet<T>()

    operator fun contains(element: T): Boolean = synchronized(lock) { element in set }

    fun addAll(elements: Collection<T>) {
        synchronized(lock) { set.addAll(elements) }
    }
}

/**
 * A dispatcher with one thread of its own, named [name] (daemon on the
 * JVM). Meant to live for the whole process: nothing closes it.
 */
@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
fun serialDispatcher(name: String): CoroutineDispatcher = newSingleThreadContext(name)

/**
 * Runs [block] in [scope] and blocks the caller until it returns; a
 * failure of [block] is thrown as is. After [timeout] the caller gets
 * [onTimeout]'s exception instead: a block that had not started yet is
 * dropped, one that runs finishes unobserved (blocking code ignores
 * cancellation).
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T> awaitBlocking(
    scope: CoroutineScope,
    timeout: Duration,
    onTimeout: () -> Throwable,
    block: () -> T,
): T {
    val result = scope.async { block() }
    val done = runBlocking { withTimeoutOrNull(timeout) { result.join() } } != null
    if (!done) {
        result.cancel()
        throw onTimeout()
    }
    return result.getCompleted()
}
