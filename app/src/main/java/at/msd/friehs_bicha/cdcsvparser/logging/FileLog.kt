package at.msd.friehs_bicha.cdcsvparser.logging


import android.util.Log
import at.msd.friehs_bicha.cdcsvparser.util.LogPrefs
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.io.files.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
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

/**
 * This class is used to log to a file.
 * When using logging:
 * For devs use FileLog.d
 * For errors use FileLog.e
 * For warnings use FileLog.w
 * For info use FileLog.i
 *
 * All lines are queued and written by a single daemon writer thread.
 *
 * The level values are the canonical ones for the whole app: the C++ core
 * mirrors them exactly (`FileLog::LOG_VERBOSE..LOG_ERROR` in the core's
 * FileLog.h) so a level can cross the JNI boundary unchanged; treat any new
 * level plumbing as this scale (android.util.Log).
 */
class FileLog {

    private data class LogEntry(val level: Int, val tag: String?, val message: String)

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
        private var minLogLevel = Log.DEBUG

        private val logQueue = LinkedBlockingQueue<LogEntry>()
        private var writerThread: Thread? = null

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
            if (maxLogLevel != -1 && (maxLogLevel < Log.VERBOSE || maxLogLevel > Log.ERROR)) {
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
            if (writerThread?.isAlive == true) return
            writerThread = thread(name = "filelog-writer", isDaemon = true) {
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
                        val entry = logQueue.poll(1, TimeUnit.SECONDS)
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
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        break
                    } catch (e: Exception) {
                        try {
                            buffer.close()
                        } catch (_: Exception) {
                            // ignore
                        }
                        buffer = null
                        try {
                            Log.e("FileLog", "Failed to write log: ${e.message}")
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
            if (maxLogLevel < Log.VERBOSE || maxLogLevel > Log.ERROR) {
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
                    Log.w("FileLog", "Could not trim log file: ${e.message}")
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
            if (Log.VERBOSE < minLogLevel) return
            Log.v(tag, message)
            if (!isInitialized) return
            logQueue.offer(LogEntry(Log.VERBOSE, tag, message))
        }

        /**
         * Send a DEBUG log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun d(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (Log.DEBUG < minLogLevel) return
            Log.d(tag, message)
            if (!isInitialized) return
            logQueue.offer(LogEntry(Log.DEBUG, tag, message))
        }

        /**
         * Send a INFO log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun i(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (Log.INFO < minLogLevel) return
            Log.i(tag, message)
            if (!isInitialized) return
            logQueue.offer(LogEntry(Log.INFO, tag, "Info: $message"))
        }

        /**
         * Send a ERROR log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun e(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (Log.ERROR < minLogLevel) return
            Log.e(tag, message)
            if (!isInitialized) return
            logQueue.offer(LogEntry(Log.ERROR, tag, "Error: $message"))
        }

        /**
         * Send a WARN log message.
         * @param tag Used to identify the source of the log message.
         * @param message The message you would like logged.
         */
        fun w(tag: String?, message: String) {
            if (!logIsEnabled) return
            if (Log.WARN < minLogLevel) return
            Log.w(tag, message)
            if (!isInitialized) return
            logQueue.offer(LogEntry(Log.WARN, tag, "Warning: $message"))
        }

        private fun logLevelToString(logLevel: Int) = when (logLevel) {
            Log.VERBOSE -> "VERBOSE"
            Log.DEBUG -> "DEBUG"
            Log.INFO -> "INFO"
            Log.WARN -> "WARN"
            Log.ERROR -> "ERROR"
            else -> "UNKNOWN"
        }
    }
}
