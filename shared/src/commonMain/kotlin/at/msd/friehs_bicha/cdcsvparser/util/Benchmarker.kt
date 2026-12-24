package at.msd.friehs_bicha.cdcsvparser.util

import at.msd.friehs_bicha.cdcsvparser.logging.FileLog

/** Logs how long an import took, from its dispatch to its first post. */
object Benchmarker {
    private var startTime = 0L

    fun start() {
        startTime = nowMs()
    }

    /** Later posts (a price pass) belong to no import. */
    fun stop() {
        if (startTime == 0L) return
        FileLog.i("Benchmarker", "Duration: ${nowMs() - startTime} ms")
        startTime = 0L
    }
}
