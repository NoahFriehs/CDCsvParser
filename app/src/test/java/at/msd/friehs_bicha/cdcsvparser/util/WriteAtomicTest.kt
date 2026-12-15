package at.msd.friehs_bicha.cdcsvparser.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** The one temp-file + rename write every store uses. */
class WriteAtomicTest {
    @get:Rule
    val dir = TemporaryFolder()

    @Test
    fun replacesTheFileAndLeavesNoTempBehind() {
        val f = File(dir.root, "cache.json")
        f.writeText("old")
        FileUtil.writeAtomic(f, "new")
        assertEquals("new", f.readText())
        assertEquals(listOf("cache.json"), dir.root.list()!!.toList())
    }

    @Test
    fun writesANewFileAndShortNames() {
        val f = File(dir.root, "k")
        FileUtil.writeAtomic(f, byteArrayOf(1, 2, 3))
        assertEquals(listOf<Byte>(1, 2, 3), f.readBytes().toList())
    }

    @Test
    fun aFailedWriteKeepsTheOldFile() {
        val f = File(dir.root, "secret.bin")
        f.writeText("old")
        val missing = File(File(dir.root, "gone"), "secret.bin")
        try {
            FileUtil.writeAtomic(missing, "new")
            fail("a write into a missing directory must throw")
        } catch (_: IOException) {
        }
        assertEquals("old", f.readText())
        assertFalse(missing.exists())
    }
}
