package at.msd.friehs_bicha.cdcsvparser.logging

/** [ConsoleLog] = the terminal the app was started from. */
private object TerminalLog : ConsoleLog {
    override fun println(level: Int, tag: String?, message: String) = kotlin.io.println("${tag.orEmpty()}: $message")
}

internal actual val consoleLog: ConsoleLog = TerminalLog
