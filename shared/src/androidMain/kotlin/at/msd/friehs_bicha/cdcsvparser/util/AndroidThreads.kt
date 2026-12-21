package at.msd.friehs_bicha.cdcsvparser.util

import android.os.Looper

/** [PlatformThreads] over java.lang.Thread and the main Looper. */
object AndroidThreads : PlatformThreads {
    override fun isMainThread(): Boolean = Looper.myLooper() == Looper.getMainLooper()

    override fun current(): Any = Thread.currentThread()

    override fun sleep(ms: Long) = Thread.sleep(ms)
}
