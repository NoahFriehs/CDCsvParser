package at.msd.friehs_bicha.cdcsvparser

import androidx.compose.ui.window.ComposeUIViewController
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppNavHost
import platform.UIKit.UIViewController

/** Called from Swift while the app launches, in the foreground or for a background refresh. */
@Suppress("unused")
fun onAppLaunch() = IosApp.prepare()

/** The whole app as one view controller; called from Swift. */
@Suppress("FunctionName", "unused")
fun MainViewController(): UIViewController {
    IosApp.start()
    // There is no account on iOS, so never a sign-in screen.
    return ComposeUIViewController { CdcsvTheme { AppNavHost(showLoginFirst = false) } }
}
