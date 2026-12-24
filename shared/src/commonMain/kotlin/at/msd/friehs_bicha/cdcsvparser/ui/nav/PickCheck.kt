package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException

/** One picked file after it was stored and its type was checked. */
internal sealed interface PickOutcome<out F> {
    data class Stored<F>(val file: F, val dedup: Boolean, val undecided: Boolean) : PickOutcome<F>

    /** The core was busy: the pick was not imported. */
    data object Busy : PickOutcome<Nothing>

    data class Failed(val message: String?) : PickOutcome<Nothing>
}

/**
 * Stores one pick ([store]: the file and whether it was a re-upload) and
 * asks whether its type must be chosen ([undecided]). A pick whose check
 * fails is never imported: it goes again ([discard], which keeps a
 * re-upload's older entry), or the history lists a file that was never
 * opened.
 */
internal fun <F> checkPick(
    store: () -> Pair<F, Boolean>,
    undecided: (F) -> Boolean,
    discard: (F, Boolean) -> Unit,
): PickOutcome<F> {
    val (file, dedup) = try {
        store()
    } catch (e: CoreBusyException) {
        return PickOutcome.Busy
    } catch (e: Throwable) {
        // Also an OutOfMemoryError: a picked video is no reason to crash.
        return PickOutcome.Failed(e.message)
    }
    return try {
        PickOutcome.Stored(file, dedup, undecided(file))
    } catch (e: CoreBusyException) {
        discard(file, dedup)
        PickOutcome.Busy
    } catch (e: Throwable) {
        discard(file, dedup)
        PickOutcome.Failed(e.message)
    }
}
