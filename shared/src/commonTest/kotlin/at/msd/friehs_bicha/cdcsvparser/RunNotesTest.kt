package at.msd.friehs_bicha.cdcsvparser

import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportRun
import at.msd.friehs_bicha.cdcsvparser.ui.nav.RunNotes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What an import reports once - and what a start must not. */
class RunNotesTest {

    @Test
    fun aStartThatReReadsTheFilesReportsNothing() {
        val notes = RunNotes(ImportRun(seq = 1, restored = true))
        assertEquals(0, notes.onPost(failedLines = 3, duplicateSkips = 0L))
        // The rebuild from two overlapping files posts its skipped rows.
        assertEquals(0, notes.onPost(failedLines = 3, duplicateSkips = 450L))
        assertFalse(notes.waiting)
    }

    @Test
    fun anImportReportsItsSkippedRowsOnce() {
        val notes = RunNotes(ImportRun(seq = 1, dedupNote = true))
        assertEquals(3, notes.onPost(failedLines = 3, duplicateSkips = 450L))
        assertEquals(0, notes.onPost(failedLines = 3, duplicateSkips = 450L))
        assertTrue(notes.waiting)
        assertEquals(true to 450L, notes.take())
        // Price passes post the same model again.
        assertEquals(0, notes.onPost(failedLines = 3, duplicateSkips = 450L))
        assertFalse(notes.waiting)
    }

    @Test
    fun aCleanImportHasNothingToWaitFor() {
        val notes = RunNotes(ImportRun(seq = 1))
        assertEquals(0, notes.onPost(failedLines = 0, duplicateSkips = 0L))
        assertFalse(notes.waiting)
        assertEquals(0, notes.onPost(failedLines = 9, duplicateSkips = 9L))
    }
}
