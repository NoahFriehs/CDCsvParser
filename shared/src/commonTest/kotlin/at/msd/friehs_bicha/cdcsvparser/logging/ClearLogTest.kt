package at.msd.friehs_bicha.cdcsvparser.logging

import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory

class ClearLogTest {

    @Test
    fun aWritableLogIsEmptied() {
        val file = Path(SystemTemporaryDirectory, "clear-log-${Random.nextLong()}.log")
        file.writeText("one\ntwo\n")
        try {
            assertTrue(FileLog.emptyFile(file))
            assertEquals("", file.readText())
        } finally {
            file.delete()
        }
    }

    @Test
    fun aLogThatCannotBeWrittenIsReportedNotThrown() {
        val missingDirectory = Path(SystemTemporaryDirectory, "no-such-dir-${Random.nextLong()}")
        assertFalse(FileLog.emptyFile(Path(missingDirectory, "core.log")))
    }
}
