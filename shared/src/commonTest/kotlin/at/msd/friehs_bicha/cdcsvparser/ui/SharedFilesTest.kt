package at.msd.friehs_bicha.cdcsvparser.ui

import at.msd.friehs_bicha.cdcsvparser.ui.nav.SharedFiles
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedFilesTest {

    @Test
    fun filesWaitTogetherAndAreHandedOutOnce() {
        val a = PickedFile { ByteArray(1) }
        val b = PickedFile { ByteArray(2) }
        SharedFiles.offer(listOf(a))
        SharedFiles.offer(emptyList())
        SharedFiles.offer(listOf(b))
        assertEquals(listOf(a, b), SharedFiles.take())
        assertEquals(emptyList(), SharedFiles.take())
        assertEquals(emptyList(), SharedFiles.files.value)
    }
}
