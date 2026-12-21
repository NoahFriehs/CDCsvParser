package at.msd.friehs_bicha.cdcsvparser.logging

import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.readLines
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.toKotlinxPath
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The log size cap: size-only gate, newest whole lines kept, no temp file left. */
class LogTrimTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun smallFileIsUntouched() {
        val f = tmp.newFile("a.log").toKotlinxPath().apply { writeText("one\ntwo\n") }
        assertFalse(LogTrim.trimIfNeeded(f, maxBytes = 100))
        assertEquals("one\ntwo\n", f.readText())
    }

    @Test
    fun fewFatLinesStillTrimByteBound() {
        // 5 lines of 99 chars + newline = 500 bytes; the old line-count gate never fired here.
        val lines = (1..5).map { "$it".padEnd(99, 'x') }
        val f = tmp.newFile("b.log").toKotlinxPath().apply { writeText(lines.joinToString("\n", postfix = "\n")) }
        assertTrue(LogTrim.trimIfNeeded(f, maxBytes = 400))
        // Budget 200 bytes = the two newest 100-byte lines, ending on a newline.
        assertEquals(lines.takeLast(2).joinToString("\n", postfix = "\n"), f.readText())
        assertEquals(listOf("b.log"), tmp.root.list()!!.toList())
    }

    @Test
    fun keepsNewestLinesInOrder() {
        val lines = (1..100).map { "line %03d".format(it) }
        val f = tmp.newFile("c.log").toKotlinxPath().apply { writeText(lines.joinToString("\n", postfix = "\n")) }
        assertTrue(LogTrim.trimIfNeeded(f, maxBytes = 200))
        val kept = f.readLines().filter { it.isNotEmpty() }
        assertEquals(lines.takeLast(kept.size), kept)
        assertTrue(f.length() <= 100)
    }
}
