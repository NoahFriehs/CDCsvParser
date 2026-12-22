package at.msd.friehs_bicha.cdcsvparser.logging

import platform.Foundation.NSLog

internal actual val consoleLog: ConsoleLog = ConsoleLog { _, tag, message -> NSLog("%@", "$tag: $message") }
