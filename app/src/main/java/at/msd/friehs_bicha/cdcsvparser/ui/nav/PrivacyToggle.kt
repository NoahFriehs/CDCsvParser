package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.Context
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_hide
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_show
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.widget.MonthWidgetStore
import at.msd.friehs_bicha.cdcsvparser.widget.WidgetStore
import org.jetbrains.compose.resources.stringResource

/** The top-bar eye: hides or shows every amount; the choice persists. */
@Composable
fun PrivacyToggle() {
    val context = LocalContext.current.applicationContext
    IconButton(onClick = { setPrivacy(context, !Privacy.hidden) }) {
        Icon(
            painterResource(if (Privacy.hidden) R.drawable.ic_visibility_off_24 else R.drawable.ic_visibility_24),
            contentDescription = stringResource(if (Privacy.hidden) Res.string.privacy_show else Res.string.privacy_hide),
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
        UiPrefs.privacyMode = on
        orBusy { CoreService.repostForDisplay() }
        // The widgets read the setting when they draw.
        WidgetStore.redraw(context)
        MonthWidgetStore.redraw(context)
    }
}
