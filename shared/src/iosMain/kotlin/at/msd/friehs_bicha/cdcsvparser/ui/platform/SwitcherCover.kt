package at.msd.friehs_bicha.cdcsvparser.ui.platform

import at.msd.friehs_bicha.cdcsvparser.util.SecureFlagCounter
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIColor
import platform.UIKit.UIView
import platform.UIKit.UIViewAutoresizingFlexibleHeight
import platform.UIKit.UIViewAutoresizingFlexibleWidth
import platform.UIKit.UIViewController
import platform.UIKit.systemBackgroundColor
import platform.darwin.NSObjectProtocol

/**
 * An opaque view over the window while the app is not active and a protected
 * screen is shown: iOS takes the app switcher's picture then. Main thread only.
 */
@OptIn(ExperimentalForeignApi::class)
internal object SwitcherCover {
    private val holders = SecureFlagCounter()
    private var observers: List<NSObjectProtocol> = emptyList()
    private var cover: UIView? = null

    fun acquire(controller: UIViewController) {
        if (!holders.acquire()) return
        val center = NSNotificationCenter.defaultCenter
        // No queue: the block runs before the picture is taken.
        observers = listOf(
            center.addObserverForName(UIApplicationWillResignActiveNotification, null, null) { show(controller) },
            center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, null) { hide() },
        )
    }

    fun release() {
        if (!holders.release()) return
        observers.forEach { NSNotificationCenter.defaultCenter.removeObserver(it) }
        observers = emptyList()
        hide()
    }

    private fun show(controller: UIViewController) {
        val window = controller.view.window ?: return
        if (cover != null) return
        cover = UIView(frame = window.bounds).apply {
            backgroundColor = UIColor.systemBackgroundColor
            autoresizingMask = UIViewAutoresizingFlexibleWidth or UIViewAutoresizingFlexibleHeight
            window.addSubview(this)
        }
    }

    private fun hide() {
        cover?.removeFromSuperview()
        cover = null
    }
}
