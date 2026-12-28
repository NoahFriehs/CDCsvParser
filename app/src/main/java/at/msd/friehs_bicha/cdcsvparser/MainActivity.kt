package at.msd.friehs_bicha.cdcsvparser

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.ui.activity.SharedIntent
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppNavHost
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppStart
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.ui.nav.SharedFiles
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pickedFileOf
import at.msd.friehs_bicha.cdcsvparser.util.EdgeToEdge
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs

/**
 * Single-activity shell: every screen is a destination of the one Compose
 * NavHost (`ui/nav/AppNavHost`). Edge-to-edge insetting happens once, here,
 * for the whole content frame.
 */
class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Both launch decisions are made once per activity start, never on a
        // restore (rotation / process restore re-deliver the same intent):
        // the sign-in screen only on the very FIRST start on this device
        // (DataStore flag, cleared by sign-in, sign-up and "use without
        // login"), and the fast-start extra from the launcher, consumed once.
        val fresh = savedInstanceState == null
        val showLoginFirst = fresh && StartupPrefs.isFirstStart
        // Before the first frame: privacy mode must never flash real amounts.
        Privacy.set(UiPrefs.privacyMode)
        SecureScreens.set(UiPrefs.secureScreens)
        // A slow cold start read the defaults above (the read stops waiting):
        // both flags follow the stored values once they are in.
        PreferenceHelper.whenLoaded {
            Privacy.set(UiPrefs.privacyMode)
            SecureScreens.set(UiPrefs.secureScreens)
        }
        DisplayLocale.refresh()
        if (fresh && intent.hasExtra("fastStart")) {
            intent.removeExtra("fastStart")
            // The overview shows the reload's progress like an import's.
            ImportDispatch.restoreStarted()
        }
        if (fresh) takeShared(intent)
        AppStart.ensureStarted(Core)
        setContent {
            CdcsvTheme {
                AppNavHost(showLoginFirst = showLoginFirst)
            }
        }
        EdgeToEdge.enable(this, findViewById(android.R.id.content))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeShared(intent)
    }

    /** Files shared with the app go the way of picked ones. */
    private fun takeShared(intent: Intent) =
        SharedFiles.offer(SharedIntent.take(intent, packageName).map { pickedFileOf(applicationContext, it) })

    /**
     * A switch between light and dark keeps the activity (an open dialog and
     * its input stay). Compose follows by itself; what the theme gave the
     * window once is set again here.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        window.setBackgroundDrawableResource(R.color.background)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            resources.getBoolean(R.bool.window_light_status_bar)
    }
}
