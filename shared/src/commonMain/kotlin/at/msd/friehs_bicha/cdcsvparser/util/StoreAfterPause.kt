package at.msd.friehs_bicha.cdcsvparser.util

import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A value typed letter by letter whose every write is expensive (a secret is
 * sealed and its file synced): stored once the typing pauses, in [scope], so
 * also after the page is left.
 */
class StoreAfterPause(private val scope: CoroutineScope, private val pauseMs: Long = 600) {
    private val waiting = atomic<(() -> Unit)?>(null)
    private var job: Job? = null

    /** Runs [store] after the pause, unless a later call replaces it. */
    fun later(store: () -> Unit) {
        job?.cancel()
        waiting.value = store
        job = scope.launch {
            delay(pauseMs)
            waiting.getAndSet(null)?.invoke()
        }
    }

    /** Stores what still waits, now: something else is about to read it. */
    fun flush() {
        job?.cancel()
        waiting.getAndSet(null)?.invoke()
    }

    /** Drops what still waits. */
    fun drop() {
        job?.cancel()
        waiting.value = null
    }
}
