package at.msd.friehs_bicha.cdcsvparser.ui.nav

import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import android.content.Context
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetStore

/** The top-bar eye: hides or shows every amount; the choice persists. */
@Composable
fun PrivacyToggle() {
    val context = LocalContext.current.applicationContext
    IconButton(onClick = { setPrivacy(context, !Privacy.hidden) }) {
        Icon(
            painterResource(if (Privacy.hidden) R.drawable.ic_visibility_off_24 else R.drawable.ic_visibility_24),
            contentDescription = stringResource(if (Privacy.hidden) R.string.privacy_show else R.string.privacy_hide),
        )
    }
}

/**
 * Switches privacy mode: the screens that format during composition follow
 * at once, the core's pre-formatted cards on the re-post.
 */
fun setPrivacy(context: Context, on: Boolean) {
    Privacy.set(on)
    PreferenceStore.saveInBackground {
        PreferenceHelper.setPrivacyMode(context, on)
        orBusy { CoreService.repostForDisplay() }
        // The widget reads the setting when it draws.
        WidgetStore.redraw(context)
    }
}
