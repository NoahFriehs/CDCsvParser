package at.msd.friehs_bicha.cdcsvparser.logging

internal actual val consoleLog: ConsoleLog = ConsoleLog { _, tag, message -> println("$tag: $message") }
