package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/** A map of at most [maxSize] entries that drops the least recently used one; thread-safe. */
class LruMap<K : Any, V : Any>(private val maxSize: Int) {
    private val lock = SynchronizedObject()

    // Insertion-ordered: a read re-inserts its entry, so the first key is the eldest.
    private val map = LinkedHashMap<K, V>()

    fun get(key: K): V? = synchronized(lock) {
        map.remove(key)?.also { map[key] = it }
    }

    fun put(key: K, value: V) = synchronized(lock) {
        map.remove(key)
        map[key] = value
        if (map.size > maxSize) map.remove(map.keys.first())
    }

    fun remove(key: K): V? = synchronized(lock) { map.remove(key) }

    fun clear() = synchronized(lock) { map.clear() }

    val size: Int get() = synchronized(lock) { map.size }
}
