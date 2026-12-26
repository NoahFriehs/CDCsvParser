package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.atomicfu.atomic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Numbers the user's imports and cloud loads, so their posts are told from an older model's. */
class ImportCount {
    private val queued = atomic(0L)
    private val begun = atomic(0L)
    private val _endedWithoutPost = MutableStateFlow(0L)

    /** The number the next [queue] gives. */
    val next: Long get() = queued.value + 1

    /** The newest one whose model work began. */
    val started: Long get() = begun.value

    /** The last one that ended without a post and without an error: nothing else tells its screen. */
    val endedWithoutPost: StateFlow<Long> = _endedWithoutPost.asStateFlow()

    fun queue(): Long = queued.incrementAndGet()

    fun begin(number: Long) {
        while (true) {
            val before = begun.value
            // A cloud load that waited for the network begins after an import queued behind it.
            if (number <= before || begun.compareAndSet(before, number)) return
        }
    }

    fun endWithoutPost(number: Long) {
        _endedWithoutPost.value = number
    }
}
