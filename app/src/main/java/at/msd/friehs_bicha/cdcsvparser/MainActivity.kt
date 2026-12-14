package at.msd.friehs_bicha.cdcsvparser

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.ui.activity.AppStart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.CdcsvTheme
import at.msd.friehs_bicha.cdcsvparser.ui.display.DisplayLocale
import at.msd.friehs_bicha.cdcsvparser.ui.nav.AppNavHost
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.util.EdgeToEdge
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens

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
        val showLoginFirst = fresh && PreferenceHelper.getIsFirstStart(applicationContext)
        // Before the first frame: privacy mode must never flash real amounts.
        Privacy.set(PreferenceHelper.getPrivacyMode(applicationContext))
        SecureScreens.set(PreferenceHelper.getSecureScreens(applicationContext))
        // A slow cold start read the defaults above (the read stops waiting):
        // both flags follow the stored values once they are in.
        val app = applicationContext
        PreferenceHelper.whenLoaded {
            Privacy.set(PreferenceHelper.getPrivacyMode(app))
            SecureScreens.set(PreferenceHelper.getSecureScreens(app))
        }
        DisplayLocale.refresh()
        if (fresh && intent.hasExtra("fastStart")) {
            intent.removeExtra("fastStart")
            // The overview shows the reload's progress like an import's.
            ImportDispatch.restoreStarted()
        }
        AppStart.ensureStarted(Core)
        setContent {
            CdcsvTheme {
                AppNavHost(showLoginFirst = showLoginFirst)
            }
        }
        EdgeToEdge.enable(this, findViewById(android.R.id.content))
    }
}
