package at.msd.friehs_bicha.cdcsvparser.util

import kotlin.native.concurrent.ThreadLocal
import platform.Foundation.NSThread

/** One object per thread: an NSThread's Kotlin wrapper is not promised to stay the same object. */
@ThreadLocal
private val threadToken = Any()

/** [PlatformThreads] over NSThread. */
object IosThreads : PlatformThreads {
    override fun isMainThread(): Boolean = NSThread.isMainThread

    override fun current(): Any = threadToken

    override fun sleep(ms: Long) = NSThread.sleepForTimeInterval(ms / 1000.0)
}
