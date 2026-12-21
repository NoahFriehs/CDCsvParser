package at.msd.friehs_bicha.cdcsvparser.logging


import at.msd.friehs_bicha.cdcsvparser.util.LogPrefs
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.io.files.Path
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.mkdirs
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import kotlinx.io.buffered
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.writeString
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlinx.io.Sink
import at.msd.friehs_bicha.cdcsvparser.util.serialDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlin.time.Duration.Companion.seconds
import kotlin.concurrent.Volatile

/**
 * This class is used to log to a file.
 * When using logging:
 * For devs use FileLog.d
 * For errors use FileLog.e
 * For warnings use FileLog.w
 * For info use FileLog.i
 *
 * All lines are queued and written by one writer coroutine on its own thread.
 *
 * The level values are the canonical ones for the whole app: the C++ core
 * mirrors them exactly (`FileLog::LOG_VERBOSE..LOG_ERROR` in the core's
 * FileLog.h) so a level can cross the JNI boundary unchanged; treat any new
 * level plumbing as this scale ([LogLevel]).
 */
class FileLog {

    private data class LogEntry(val level: Int, val tag: String?, val message: String)

    @OptIn(ExperimentalCoroutinesApi::class)
    companion object {
        private var logIsEnabled = true
        private var isInitialized = false
        private var LOG_FILENAME = "CDCsvParser.log"
        private val dateTimeFormatter = LocalDateTime.Format {
            date(LocalDate.Formats.ISO)
            char(' ')
            hour(); char(':'); minute(); char(':'); second(); char('.'); secondFraction(3)
        }

        // A level is written if it is at least this "minimum" level.
        // (Legacy naming: stored as "maxLogLevel" in the preferences.)
        private var minLogLevel = LogLevel.DEBUG

        private val console: ConsoleLog = AndroidConsoleLog

        private val logQueue = Channel<LogEntry>(Channel.UNLIMITED)
        private var writer: Job? = null
        private val writerScope = CoroutineScope(serialDispatcher("filelog-writer"))

        // Bumped whenever LOG_FILENAME changes so the writer reopens the file.
        @Volatile
        private var logFileEpoch = 0

        /**
         * Initialize the FileLog
         * @param logFilename The filename of the log file
         * @param logEnabled If logging is enabled
         * @param maxLogLevel The min log level to write (-1 = keep the stored value)
         * @return If the initialization was successful or not
         */
        fun init(logFilename: String? = null, logEnabled: Boolean = true, maxLogLevel: Int = -1): Boolean {
            logIsEnabled = logEnabled
            if (!logIsEnabled) return isInitialized
            LOG_FILENAME = if (logFilename == null) {
                LogPrefs.logFilename
            } else {
                LogPrefs.logFilename = logFilename
                logFilename
            }
            if (maxLogLevel != -1 && (maxLogLevel < LogLevel.VERBOSE || maxLogLevel > LogLevel.ERROR)) {
                e("FileLog", "Invalid min log level $maxLogLevel")
                return false
            }
            val storedLevel = LogPrefs.maxLogLevel

            minLogLevel = if (maxLogLevel == -1) {
                storedLevel
            } else {
                LogPrefs.maxLogLevel = maxLogLevel
                maxLogLevel
            }

            createLogFileIfNeeded()
            startWriterThread()

            isInitialized = true
            d("FileLog", "Initialized")
            return isInitialized
        }

        private fun startWriterThread() {
            if (writer?.isActive == true) return
            writer = writerScope.launch {
                var buffer: Sink? = null
                var openEpoch = Int.MIN_VALUE
                var sinceFlush = 0
                while (true) {
                    val epoch = logFileEpoch
                    if (epoch != openEpoch || buffer == null) {
                        try {
                            buffer?.close()
                        } catch (_: Exception) {
                            // ignore
                        }
                        buffer = SystemFileSystem.sink(Path(AppDirs.filesDir, LOG_FILENAME), append = true).buffered()
                        openEpoch = epoch
                        sinceFlush = 0
                    }
                    try {
                        // A select, not withTimeout around receive: a timeout racing
                        // the receive could drop the line it just took.
                        val entry = select {
                            logQueue.onReceive { it }
                            onTimeout(1.seconds) { null }
                        }
                        if (entry == null) {
                            if (sinceFlush > 0) {
                                buffer.flush()
                                sinceFlush = 0
                            }
                            continue
                        }
                        val timestamp = LocalDateTime.now().format(dateTimeFormatter)
                        buffer.writeString("$timestamp ${logLevelToString(entry.level)} ${entry.tag}: ${entry.message}\n")
                        sinceFlush++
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
                        try {
                            console.println(LogLevel.ERROR, "FileLog", "Failed to write log: ${e.message}")
                        } catch (_: Exception) {
                            // ignore, logging must never crash the app
                        }
                    }
                }
                try {
                    buffer.flush()
                    buffer.close()
                } catch (_: Exception) {
                    // ignore
                }
            }
        }

        fun setMaxLogLevel(maxLogLevel: Int) {
            if (maxLogLevel < LogLevel.VERBOSE || maxLogLevel > LogLevel.ERROR) {
                e("FileLog", "Invalid min log level $maxLogLevel")
                return
            }
            minLogLevel = maxLogLevel
            LogPrefs.maxLogLevel = maxLogLevel
        }

        fun getMaxLogLevel(): Int {
            return minLogLevel
        }

        fun getLogFilename(): String {
            return LOG_FILENAME
        }

        fun setLogFilename(logFilename: String) {
            LOG_FILENAME = logFilename
            logFileEpoch++
            LogPrefs.logFilename = logFilename
            createLogFileIfNeeded()
        }

        private fun createLogFileIfNeeded() {
            val logFile = Path(AppDirs.filesDir, LOG_FILENAME)
            if (!logFile.exists()) {
                logFile.parent?.mkdirs()
                logFile.writeText("")
            } else {
                try {
                    // The trim renames a new file over the old one: a live
                    // writer must reopen, or it keeps appending to the
                    // replaced file.
                    if (LogTrim.trimIfNeeded(logFile)) logFileEpoch++
                } catch (e: Exception) {
                    console.println(LogLevel.WARN, "FileLog", "Could not trim log file: ${e.message}")
                }
            }
        }

        fun clearLog() {
            val logFile = Path(AppDirs.filesDir, LOG_FILENAME)
            logFile.writeText("")
        }

        fun getLogFiles(): Path {
            return Path(AppDirs.filesDir, LOG_FILENAME)
        }

        /**
         * Send a VERBOSE log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun v(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (LogLevel.VERBOSE < minLogLevel) return
            console.println(LogLevel.VERBOSE, tag, message)
            if (!isInitialized) return
            logQueue.trySend(LogEntry(LogLevel.VERBOSE, tag, message))
        }

        /**
         * Send a DEBUG log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun d(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (LogLevel.DEBUG < minLogLevel) return
            console.println(LogLevel.DEBUG, tag, message)
            if (!isInitialized) return
            logQueue.trySend(LogEntry(LogLevel.DEBUG, tag, message))
        }

        /**
         * Send a INFO log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun i(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (LogLevel.INFO < minLogLevel) return
            console.println(LogLevel.INFO, tag, message)
            if (!isInitialized) return
            logQueue.trySend(LogEntry(LogLevel.INFO, tag, "Info: $message"))
        }

        /**
         * Send a ERROR log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun e(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (LogLevel.ERROR < minLogLevel) return
            console.println(LogLevel.ERROR, tag, message)
            if (!isInitialized) return
            logQueue.trySend(LogEntry(LogLevel.ERROR, tag, "Error: $message"))
        }

        /**
         * Send a WARN log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun w(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (LogLevel.WARN < minLogLevel) return
            console.println(LogLevel.WARN, tag, message)
            if (!isInitialized) return
            logQueue.trySend(LogEntry(LogLevel.WARN, tag, "Warning: $message"))
        }

        private fun logLevelToString(logLevel: Int) = when (logLevel) {
            LogLevel.VERBOSE -> "VERBOSE"
            LogLevel.DEBUG -> "DEBUG"
            LogLevel.INFO -> "INFO"
            LogLevel.WARN -> "WARN"
            LogLevel.ERROR -> "ERROR"
            else -> "UNKNOWN"
        }
    }
}
