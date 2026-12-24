package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.nav.PendingDeletes
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PendingDeletesTest {

    @Test
    fun aSwipedFileIsDeletedOnceItsTimeIsOver() {
        val pending = PendingDeletes()
        pending.add("a.csv")
        assertTrue("a.csv" in pending)
        assertTrue(pending.due("a.csv"))
        assertFalse("a.csv" in pending)
    }

    /** Swiped away, then imported again before the undo time ends. */
    @Test
    fun anImportCallsTheDeletionOff() {
        val pending = PendingDeletes()
        pending.add("a.csv")
        pending.add("b.csv")
        pending.callOff("a.csv")
        assertFalse("a.csv" in pending)
        assertFalse(pending.due("a.csv"))
        assertTrue(pending.due("b.csv"))
    }
}
