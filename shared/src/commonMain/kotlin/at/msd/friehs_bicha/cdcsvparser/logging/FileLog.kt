package at.msd.friehs_bicha.cdcsvparser.logging

import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.LogPrefs
import at.msd.friehs_bicha.cdcsvparser.util.serialDispatcher
import at.msd.friehs_bicha.cdcsvparser.util.writeText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds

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

    companion object {
        private const val MAX_QUEUED_LINES = 10_000

        private var logIsEnabled = true
        private var isInitialized = false
        private var LOG_FILENAME = "CDCsvParser.log"

        // A level is written if it is at least this "minimum" level.
        // (Legacy naming: stored as "maxLogLevel" in the preferences.)
        private var minLogLevel = LogLevel.DEBUG

        private val console: ConsoleLog = consoleLog

        // Bounded, oldest out: the lines wait here while the file cannot be opened.
        private val logQueue = Channel<LogEntry>(MAX_QUEUED_LINES, BufferOverflow.DROP_OLDEST)
        private val emptying = Channel<CompletableDeferred<Boolean>>(Channel.UNLIMITED)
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
                LogFileWriter(logQueue, console, { logFileEpoch }, keep = { LocalData.keeps }, emptying = emptying, file = { getLogFiles() }).run()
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

        private fun createLogFileIfNeeded() {
            if (LogFileWriter.prepare(getLogFiles(), console)) logFileEpoch++
        }

        /**
         * Empties the app log; false = it could not be written. The writer
         * does it: lines it still holds would land in the emptied file.
         */
        suspend fun clearLog(): Boolean {
            if (writer?.isActive != true) return emptyFile(getLogFiles())
            val request = CompletableDeferred<Boolean>()
            emptying.trySend(request)
            // No answer while the writer waits for a file it cannot open; the request stays and goes first then.
            return withTimeoutOrNull(2.seconds) { request.await() } ?: emptyFile(getLogFiles())
        }

        /** Empties the log file [path]; false = it could not be written (a full disk, a missing directory). */
        fun emptyFile(path: Path): Boolean = try {
            path.writeText("")
            true
        } catch (e: IOException) {
            w("FileLog", "Clearing ${path.name} failed: ${e.message}")
            false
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

        /** [e] for an uncaught exception: on disk when it returns, since the process ends right after. */
        fun crash(tag: String?, message: String) {
            if (!logIsEnabled) return
            console.println(LogLevel.ERROR, tag, message)
            if (!isInitialized || !LocalData.keeps) return
            LogFileWriter.appendNow(getLogFiles(), LogEntry(LogLevel.ERROR, tag, "Error: $message"))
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
    }
}
