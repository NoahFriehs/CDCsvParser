package at.msd.friehs_bicha.cdcsvparser.ui.nav

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * The history files swiped away whose undo time still runs: hidden from the
 * list, still on disk. An import of such a file means the user wants it, so
 * it calls the deletion off (a cloud restore does so from the core thread).
 */
class PendingDeletes {
    private val lock = SynchronizedObject()
    private val names = HashSet<String>()

    fun add(name: String) {
        synchronized(lock) { names.add(name) }
    }

    operator fun contains(name: String): Boolean = synchronized(lock) { name in names }

    val isEmpty: Boolean get() = synchronized(lock) { names.isEmpty() }

    /** The file stays: an undo, or an import of it. */
    fun callOff(name: String) {
        synchronized(lock) { names.remove(name) }
    }

    /** The model they belong to is gone. */
    fun callOffAll() {
        synchronized(lock) { names.clear() }
    }

    /** The undo time is over: true = delete the file now, false = it was called off. */
    fun due(name: String): Boolean = synchronized(lock) { names.remove(name) }
}
