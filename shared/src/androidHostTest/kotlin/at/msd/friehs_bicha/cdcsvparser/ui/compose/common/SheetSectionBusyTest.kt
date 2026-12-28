package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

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

    @Test
    fun `a refused line among several is told`() = runBlocking {
        val section = SheetSection(kind = "DP", parse = { it }, idOf = { it }, read = { emptyList() }, write = { "bad" !in it }) {}
        assertEquals(false, section.upsertAll(listOf("DP;1", "DP;bad")))
        assertTrue(section.coreRejected)
        assertEquals(true, section.upsertAll(listOf("DP;1")))
        assertEquals(false, section.coreRejected)
    }
}
