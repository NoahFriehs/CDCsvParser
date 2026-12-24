package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.ui.nav.PickOutcome
import at.msd.friehs_bicha.cdcsvparser.ui.nav.checkPick
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A picked file is stored before its type check. When the check cannot
 * run (the core is busy with a long import, a read fails), the file is
 * never imported - it must not stay behind in the history as an entry
 * that was never opened. A re-upload of an existing entry stays.
 */
class PickCheckTest {

    private val discarded = mutableListOf<Pair<String, Boolean>>()
    private fun discard(file: String, dedup: Boolean) {
        discarded += file to dedup
    }

    @Test
    fun aBusyCoreDropsTheNewPick() {
        val outcome = checkPick(
            store = { "2026-12-14-23-00-00.csv" to false },
            undecided = { throw CoreBusyException(RuntimeException("timeout")) },
            discard = ::discard,
        )
        assertEquals(PickOutcome.Busy, outcome)
        assertEquals(listOf("2026-12-14-23-00-00.csv" to false), discarded)
    }

    @Test
    fun aFailedTypeCheckDropsTheNewPick() {
        val outcome = checkPick(
            store = { "a.csv" to false },
            undecided = { throw IOException("gone") },
            discard = ::discard,
        )
        assertTrue(outcome is PickOutcome.Failed)
        assertEquals(listOf("a.csv" to false), discarded)
    }

    @Test
    fun aReUploadIsHandedToDiscardAsSuch() {
        checkPick(
            store = { "old.csv" to true },
            undecided = { throw CoreBusyException(RuntimeException("timeout")) },
            discard = ::discard,
        )
        // discardPick keeps a dedup hit (an older entry): it must learn which one it is.
        assertEquals(listOf("old.csv" to true), discarded)
    }

    @Test
    fun aFailedStoreHasNothingToDrop() {
        val outcome = checkPick<String>(
            store = { throw IOException("no stream") },
            undecided = { false },
            discard = ::discard,
        )
        assertEquals(PickOutcome.Failed("no stream"), outcome)
        assertTrue(discarded.isEmpty())
    }

    @Test
    fun aCheckedPickIsStored() {
        val outcome = checkPick(store = { "b.csv" to false }, undecided = { true }, discard = ::discard)
        assertEquals(PickOutcome.Stored("b.csv", dedup = false, undecided = true), outcome)
        assertTrue(discarded.isEmpty())
    }

    @Test
    fun aFileTooLargeForTheMemoryIsAFailedPick() {
        val outcome = checkPick<String>(store = { throw Error("out of memory") }, undecided = { false }, discard = ::discard)
        assertEquals(PickOutcome.Failed("out of memory"), outcome)
    }
}
