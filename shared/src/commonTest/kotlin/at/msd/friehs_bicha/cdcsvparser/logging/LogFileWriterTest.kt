package at.msd.friehs_bicha.cdcsvparser.logging

import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.deleteRecursively
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.mkdirs
import at.msd.friehs_bicha.cdcsvparser.util.readText
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.files.Path
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** A log file that cannot be opened must not end the app, and its lines arrive once it can. */
class LogFileWriterTest {

    private val dir = Path(SystemTemporaryDirectory, "logwriter-${Random.nextLong().toULong()}")
    private val logDir = Path(dir, "log")
    private val file = Path(logDir, "app.log")
    private val console = Channel<String>(Channel.UNLIMITED)
    private val consoleLog = ConsoleLog { _, _, message -> console.trySend(message) }

    @BeforeTest
    fun setUp() = dir.mkdirs()

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    /** Runs a writer over [entries] while [block] runs; answers what the writer died of. */
    private fun withWriter(entries: Channel<LogEntry>, block: suspend () -> Unit): Throwable? = runBlocking {
        val writer = async(Dispatchers.Default) {
            runCatching { LogFileWriter(entries, consoleLog, { 0 }, 50.milliseconds) { file }.run() }.exceptionOrNull()
        }
        block()
        if (writer.isCompleted) return@runBlocking writer.await()
        writer.cancelAndJoin()
        null
    }

    private suspend fun waitFor(condition: () -> Boolean): Boolean =
        withTimeoutOrNull(10.seconds) { while (!condition()) delay(20.milliseconds) } != null

    @Test
    fun writesTheQueuedLines() {
        logDir.mkdirs()
        val entries = Channel<LogEntry>(Channel.UNLIMITED)
        entries.trySend(LogEntry(LogLevel.WARN, "Tag", "one"))
        val death = withWriter(entries) { waitFor { file.exists() && "one" in file.readText() } }
        assertEquals(null, death)
        assertTrue(file.readText().endsWith(" WARN Tag: one\n"), file.readText())
    }

    /** The PC app stays open for days: only the start of the app cut the file before. */
    @Test
    fun theFileStaysSmallWhileTheAppRuns() {
        logDir.mkdirs()
        val entries = Channel<LogEntry>(Channel.UNLIMITED)
        repeat(2_000) { entries.trySend(LogEntry(LogLevel.INFO, "Tag", "line $it ".padEnd(60, 'ü'))) }
        runBlocking {
            val writer = async(Dispatchers.Default) { LogFileWriter(entries, consoleLog, { 0 }, maxBytes = 20_000) { file }.run() }
            waitFor { file.exists() && "line 1999 " in file.readText() }
            writer.cancelAndJoin()
        }
        assertTrue(file.length() <= 20_000, "${file.length()} bytes")
        val lines = file.readText().trimEnd('\n').lines()
        assertEquals(List(lines.size) { 2_000 - lines.size + it }, lines.map { it.substringAfter("Tag: line ").substringBefore(' ').toInt() })
        assertTrue(lines.size > 50, "${lines.size} lines")
    }

    /** The user deletes everything while lines still wait in the writer and in the queue. */
    @Test
    fun linesFromBeforeAnEmptyingAreNotWrittenAfterIt() {
        logDir.mkdirs()
        val entries = Channel<LogEntry>(Channel.UNLIMITED)
        val emptying = Channel<CompletableDeferred<Boolean>>(Channel.UNLIMITED)
        val emptied = runBlocking {
            val writer = async(Dispatchers.Default) {
                LogFileWriter(entries, consoleLog, { 0 }, emptying = emptying) { file }.run()
            }
            entries.send(LogEntry(LogLevel.INFO, "Tag", "before"))
            // Taken by the writer, not flushed yet.
            waitFor { entries.isEmpty }
            val request = CompletableDeferred<Boolean>()
            entries.send(LogEntry(LogLevel.INFO, "Tag", "queued before"))
            emptying.send(request)
            val answer = withTimeoutOrNull(5.seconds) { request.await() }
            entries.send(LogEntry(LogLevel.INFO, "Tag", "after"))
            waitFor { "after" in file.readText() }
            writer.cancelAndJoin()
            answer
        }
        assertEquals(true, emptied)
        assertFalse("before" in file.readText(), file.readText())
        assertTrue("after" in file.readText(), file.readText())
    }

    @Test
    fun anUnopenableFileIsReportedAndItsLinesArriveLater() {
        // A plain file where the log directory belongs: the open fails.
        logDir.writeText("")
        val entries = Channel<LogEntry>(Channel.UNLIMITED)
        entries.trySend(LogEntry(LogLevel.INFO, "Tag", "early"))
        var arrived = false
        val death = withWriter(entries) {
            withTimeoutOrNull(3.seconds) { console.receive() }
            logDir.delete()
            arrived = waitFor { file.exists() && "early" in file.readText() }
        }
        assertEquals(null, death)
        assertTrue(arrived, "the line reached the file after the directory came back")
    }

    @Test
    fun preparingAnUnwritableFileDoesNotThrow() {
        logDir.writeText("")
        val failure = runCatching { assertFalse(LogFileWriter.prepare(file, consoleLog)) }.exceptionOrNull()
        assertEquals(null, failure)
        assertTrue(console.tryReceive().isSuccess, "the failure is on the console")
    }
}
