package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.atomicfu.atomic

/**
 * Counts the wipes of this process (all data, or the price caches). A background job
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

    private val dataWipes = atomic(0L)

    /** The "delete all data" runs alone: a price cache delete must not stop an import. */
    fun currentData(): Long = dataWipes.value

    /** Marks a wipe of all data. */
    fun bumpData() {
        bump()
        dataWipes.incrementAndGet()
    }
}
