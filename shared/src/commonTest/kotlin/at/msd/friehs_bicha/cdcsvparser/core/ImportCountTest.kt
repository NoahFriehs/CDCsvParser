package at.msd.friehs_bicha.cdcsvparser.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ImportCountTest {

    /** A cloud load waits for the network; an import queued behind it is read meanwhile. */
    @Test
    fun anImportThatOvertakesAWaitingCloudLoadCountsAsBegun() {
        val count = ImportCount()
        val load = count.queue()
        val import = count.queue()
        count.begin(import)
        assertEquals(import, count.started)
        count.begin(load)
        assertEquals(import, count.started)
        assertEquals(import + 1, count.next)
    }

    @Test
    fun aLoadThatChangedNothingReportsItsEnd() {
        val count = ImportCount()
        val load = count.queue()
        count.endWithoutPost(load)
        assertEquals(load, count.endedWithoutPost.value)
    }
}
