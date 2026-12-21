package at.msd.friehs_bicha.cdcsvparser.logging

/**
 * The log levels. The C++ core's FileLog.h uses the same numbers (they are
 * Android's Log levels), so a level crosses the JNI boundary unchanged.
 */
object LogLevel {
    const val VERBOSE = 2
    const val DEBUG = 3
    const val INFO = 4
    const val WARN = 5
    const val ERROR = 6
}

/** The platform's console log, next to the log file. */
fun interface ConsoleLog {
    fun println(level: Int, tag: String?, message: String)
}
