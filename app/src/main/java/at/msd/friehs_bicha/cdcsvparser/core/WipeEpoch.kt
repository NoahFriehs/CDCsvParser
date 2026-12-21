package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.atomicfu.atomic

/**
 * Counts the "delete all data" runs of this process. A background job
 * reads it before its network call and stores its answer only when no
 * wipe ran in between: a fetch that started before the wipe would
 * otherwise write the deleted caches back.
 */
object WipeEpoch {
    private val count = atomic(0L)

    fun current(): Long = count.value

    /** Marks a wipe (called when the wipe starts, before any store is deleted). */
    fun bump() {
        count.incrementAndGet()
    }
}
