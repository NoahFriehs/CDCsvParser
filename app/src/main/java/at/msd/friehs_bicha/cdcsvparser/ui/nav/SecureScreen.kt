package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import at.msd.friehs_bicha.cdcsvparser.util.SecureFlagCounter
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import java.util.WeakHashMap

private val counters = WeakHashMap<Window, SecureFlagCounter>()

/** Marks the calling screen as protected (see [SecureScreens]). */
@Composable
fun SecureWhileShown() {
    val window = LocalActivity.current?.window ?: return
    val on = SecureScreens.enabled
    DisposableEffect(window, on) {
        if (!on) return@DisposableEffect onDispose {}
        val counter = counters.getOrPut(window) { SecureFlagCounter() }
        if (counter.acquire()) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            if (counter.release()) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
