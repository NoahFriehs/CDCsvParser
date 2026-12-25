package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetSectionBusyTest {

    @Test
    fun `a list is read again when the core was busy after a post`() = runBlocking {
        var reads = 0
        val section = SheetSection(
            kind = "G", parse = { it }, idOf = { it },
            read = { if (reads++ == 0) throw CoreBusyException(IllegalStateException("test")) else listOf("G;1") },
        ) {}
        section.load()
        assertTrue(section.loaded)
        assertEquals(listOf("G;1"), section.rows)
    }
}
