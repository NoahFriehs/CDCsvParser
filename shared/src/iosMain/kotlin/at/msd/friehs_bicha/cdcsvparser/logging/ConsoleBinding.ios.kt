package at.msd.friehs_bicha.cdcsvparser.logging

import platform.Foundation.NSLog
import platform.Foundation.NSString

// A Kotlin String passed to a C variadic function arrives as a char pointer,
// which "%@" would read as an object: it has to go in as an NSString.
@Suppress("CAST_NEVER_SUCCEEDS")
internal actual val consoleLog: ConsoleLog = ConsoleLog { _, tag, message -> NSLog("%@", "$tag: $message" as NSString) }
