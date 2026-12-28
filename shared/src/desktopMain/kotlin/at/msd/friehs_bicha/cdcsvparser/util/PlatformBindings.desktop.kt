package at.msd.friehs_bicha.cdcsvparser.util

import javax.swing.SwingUtilities

private object DesktopThreads : PlatformThreads {
    override fun isMainThread(): Boolean = SwingUtilities.isEventDispatchThread()
    override fun current(): Any = Thread.currentThread()
    override fun sleep(ms: Long) = Thread.sleep(ms)
}

internal actual val platformFmt: PlatformFmt = AndroidFmt

internal actual val platformFs: PlatformFs = AndroidFs

internal actual val platformThreads: PlatformThreads = DesktopThreads

internal actual val imageCodec: ImageCodec = SkiaImageCodec

internal actual val passwordCipher: PasswordCipher? = JcePasswordCipher
