package at.msd.friehs_bicha.cdcsvparser.logging

import android.util.Log

/** [ConsoleLog] = logcat. */
object AndroidConsoleLog : ConsoleLog {
    override fun println(level: Int, tag: String?, message: String) {
        Log.println(level, tag, message)
    }
}
