package at.msd.friehs_bicha.cdcsvparser.logging

/** Whether somebody reads along: started from a menu, a system can store what is printed, and no wipe reaches that. */
internal val hasTerminal: Boolean = System.console() != null

/** [ConsoleLog] = the terminal the app was started from; without one ([shown]) nothing is printed. */
internal class TerminalLog(private val shown: Boolean) : ConsoleLog {
    override fun println(level: Int, tag: String?, message: String) {
        if (shown) kotlin.io.println("${tag.orEmpty()}: $message")
    }
}

internal actual val consoleLog: ConsoleLog = TerminalLog(hasTerminal)
