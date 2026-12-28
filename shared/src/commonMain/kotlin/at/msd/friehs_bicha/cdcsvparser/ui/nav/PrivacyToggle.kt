package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.orBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_visibility_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_visibility_off_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_hide
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_show
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.platform.homeWidgets
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The top-bar eye: hides or shows every amount; the choice persists. */
@Composable
fun PrivacyToggle() {
    HintIconButton(stringResource(if (Privacy.hidden) Res.string.privacy_show else Res.string.privacy_hide), onClick = { setPrivacy(!Privacy.hidden) }) {
        Icon(
            painterResource(if (Privacy.hidden) Res.drawable.ic_visibility_off_24 else Res.drawable.ic_visibility_24),
            contentDescription = stringResource(if (Privacy.hidden) Res.string.privacy_show else Res.string.privacy_hide),
        )
    }
}

/**
 * Switches privacy mode: the screens that format during composition follow
 * at once, the core's pre-formatted cards on the re-post.
 */
fun setPrivacy(on: Boolean) {
    Privacy.set(on)
    PreferenceStore.saveInBackground {
        UiPrefs.privacyMode = on
        // The widgets read the setting when they draw; the re-post can wait for a long import.
        homeWidgets?.redraw()
        orBusy { CoreService.repostForDisplay() }
    }
}
