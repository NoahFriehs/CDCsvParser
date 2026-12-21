package at.msd.friehs_bicha.cdcsvparser.util

/** What the logic needs from the platform's threads. */
interface PlatformThreads {
    /** True on the UI thread. */
    fun isMainThread(): Boolean

    /** The calling thread; compare by identity only. */
    fun current(): Any

    /** Blocks the calling thread (a worker; never the UI or the core thread). */
    fun sleep(ms: Long)
}

object PlatformThread : PlatformThreads by platformThreads
