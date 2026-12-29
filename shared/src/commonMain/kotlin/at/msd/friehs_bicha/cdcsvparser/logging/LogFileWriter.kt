package at.msd.friehs_bicha.cdcsvparser.logging

import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.mkdirs
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal data class LogEntry(
    val level: Int,
    val tag: String?,
    val message: String,
    /** When it was logged: the line may wait for the file. */
    val at: LocalDateTime = LocalDateTime.now(),
)

/**
 * Appends the queued [entries] to the log file until it is cancelled.
 * [file] is read again whenever [epoch] changes (renamed or trimmed file).
 * A file that cannot be opened is tried again every [retryDelay]; its lines
 * wait in the queue.
 */
internal class LogFileWriter(
    private val entries: ReceiveChannel<LogEntry>,
    private val console: ConsoleLog,
    private val epoch: () -> Int,
    private val retryDelay: Duration = 5.seconds,
    /** False = the line goes nowhere but the console (the user keeps no data). */
    private val keep: () -> Boolean = { true },
    /** The file is cut to its newest half once it holds more. */
    private val maxBytes: Long = MAX_BYTES,
    /** Asks for an empty file; answered with whether it could be written. */
    private val emptying: ReceiveChannel<CompletableDeferred<Boolean>> = Channel(),
    private val file: () -> Path,
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run() {
        var buffer: Sink? = null
        var openEpoch = Int.MIN_VALUE
        var sinceFlush = 0
        var openFailed = false
        var size = 0L
        var cutAt = maxBytes
        var reopen = false
        while (true) {
            val epoch = epoch()
            if (epoch != openEpoch || buffer == null || reopen) {
                reopen = false
                try {
                    buffer?.close()
                } catch (_: Exception) {
                    // ignore
                }
                buffer = null
                try {
                    val target = file()
                    target.parent?.mkdirs()
                    buffer = SystemFileSystem.sink(target, append = true).buffered()
                    size = target.length()
                } catch (e: Exception) {
                    // Once per outage: the retries would flood the console.
                    if (!openFailed) report("Could not open log file: ${e.message}")
                    openFailed = true
                    delay(retryDelay)
                    continue
                }
                openFailed = false
                openEpoch = epoch
                sinceFlush = 0
            }
            try {
                // A select, not withTimeout around receive: a timeout racing
                // the receive could drop the line it just took.
                var request: CompletableDeferred<Boolean>? = null
                val entry = select {
                    emptying.onReceive {
                        request = it
                        null
                    }
                    entries.onReceive { it }
                    onTimeout(1.seconds) { null }
                }
                request?.let {
                    // What was logged before goes too: written later, it would stand in the emptied file.
                    while (entries.tryReceive().isSuccess) Unit
                    try {
                        buffer.flush()
                    } catch (_: Exception) {
                        // The file is emptied anyway.
                    }
                    sinceFlush = 0
                    size = 0
                    it.complete(truncate(file()))
                    continue
                }
                if (entry == null) {
                    if (sinceFlush > 0) {
                        buffer.flush()
                        sinceFlush = 0
                    }
                    continue
                }
                if (!keep()) continue
                val line = lineOf(entry).encodeToByteArray()
                buffer.write(line)
                size += line.size
                sinceFlush++
                if (size > cutAt) {
                    // Closed first: the cut replaces the file. The next round opens the new one.
                    buffer.close()
                    reopen = true
                    // A file that cannot be replaced is not read again for every line.
                    cutAt = if (LogTrim.trimIfNeeded(file(), maxBytes)) maxBytes else size + maxBytes
                    continue
                }
                if (sinceFlush >= 20) {
                    buffer.flush()
                    sinceFlush = 0
                }
            } catch (e: CancellationException) {
                break
            } catch (e: Exception) {
                try {
                    buffer.close()
                } catch (_: Exception) {
                    // ignore
                }
                buffer = null
                report("Failed to write log: ${e.message}")
            }
        }
        try {
            buffer.flush()
            buffer.close()
        } catch (_: Exception) {
            // ignore
        }
    }

    private fun truncate(path: Path): Boolean = try {
        path.writeText("")
        true
    } catch (e: Exception) {
        report("Clearing ${path.name} failed: ${e.message}")
        false
    }

    private fun report(message: String) {
        try {
            console.println(LogLevel.ERROR, "FileLog", message)
        } catch (_: Exception) {
            // ignore, logging must never crash the app
        }
    }

    companion object {
        /** For a process that runs for days; the start of the app cuts to less ([LogTrim.MAX_BYTES]). */
        private const val MAX_BYTES = 1_000_000L

        /** Appends one line and closes the file: for a process about to end, which no queue survives. */
        fun appendNow(file: Path, entry: LogEntry) {
            file.parent?.mkdirs()
            SystemFileSystem.sink(file, append = true).buffered().use { it.writeString(lineOf(entry)) }
        }

        private fun lineOf(entry: LogEntry) =
            "${entry.at.format(dateTimeFormatter)} ${levelName(entry.level)} ${entry.tag}: ${entry.message}\n"

        private val dateTimeFormatter = LocalDateTime.Format {
            date(LocalDate.Formats.ISO)
            char(' ')
            hour(); char(':'); minute(); char(':'); second(); char('.'); secondFraction(3)
        }

        private fun levelName(logLevel: Int) = when (logLevel) {
            LogLevel.VERBOSE -> "VERBOSE"
            LogLevel.DEBUG -> "DEBUG"
            LogLevel.INFO -> "INFO"
            LogLevel.WARN -> "WARN"
            LogLevel.ERROR -> "ERROR"
            else -> "UNKNOWN"
        }

        /**
         * Creates the log [file] when it is missing, else trims it. A failure
         * only reaches the console: the writer keeps trying to open the file.
         *
         * @return true when the file was replaced: a live writer must reopen
         * it, or it keeps appending to the replaced file
         */
        fun prepare(file: Path, console: ConsoleLog): Boolean {
            return try {
                if (file.exists()) {
                    LogTrim.trimIfNeeded(file)
                } else {
                    file.parent?.mkdirs()
                    file.writeText("")
                    false
                }
            } catch (e: Exception) {
                console.println(LogLevel.WARN, "FileLog", "Could not prepare log file: ${e.message}")
                false
            }
        }
    }
}
