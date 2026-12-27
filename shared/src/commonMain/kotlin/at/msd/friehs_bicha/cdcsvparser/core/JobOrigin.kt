package at.msd.friehs_bicha.cdcsvparser.core

import kotlinx.atomicfu.atomic

/**
 * What was true when a piece of work on the model was asked for. It runs
 * later, behind whatever was queued before it: it compares with this instead
 * of trusting what the asker saw. Everything else it needs (the model's file
 * list first of all) it reads itself, when it runs.
 */
class JobOrigin private constructor(private val wipe: Long, private val model: Long) {

    /** All data was deleted since: the work would write some of it back. */
    val wiped: Boolean get() = WipeEpoch.currentData() != wipe

    /** An import, a removal or a cloud load changed the model since: a rebuild of the older one is obsolete. */
    val modelChanged: Boolean get() = models.value != model

    companion object {
        private val models = atomic(0L)

        fun now() = JobOrigin(WipeEpoch.currentData(), models.value)

        /** Another set of files or rows is the model now (core thread). */
        internal fun modelReplaced() {
            models.incrementAndGet()
        }
    }
}
