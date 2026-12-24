package at.msd.friehs_bicha.cdcsvparser.logging

import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory

class CrashLineTest {

    /** The process is killed right after: no writer coroutine, no flush timer. */
    @Test
    fun aCrashIsOnDiskWhenTheCallReturns() {
        val file = Path(SystemTemporaryDirectory, "crash-${Random.nextLong()}.log")
        file.writeText("before\n")
        try {
            LogFileWriter.appendNow(file, LogEntry(LogLevel.ERROR, "Crash", "boom\n\tat x"))
            val text = file.readText()
            assertTrue(text.startsWith("before\n") && text.endsWith(" ERROR Crash: boom\n\tat x\n"), text)
        } finally {
            file.delete()
        }
    }
}
