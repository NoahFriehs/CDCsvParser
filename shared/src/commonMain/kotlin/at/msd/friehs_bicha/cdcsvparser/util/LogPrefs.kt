package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.LogLevel
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.LOG_FILENAME
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper.MAX_LOG_LEVEL

/** The app log's file and level. */
object LogPrefs {
    var logFilename: String
        get() = PreferenceStore.str(LOG_FILENAME) ?: "log/CDCsvParser.log"
        set(value) = PreferenceStore.write(LOG_FILENAME, value)

    var maxLogLevel: Int
        get() {
            PreferenceStore.awaitLoaded()
            return PreferenceStore.cachedInt(MAX_LOG_LEVEL) ?: LogLevel.DEBUG
        }
        set(value) = PreferenceStore.write(MAX_LOG_LEVEL, value)
}
