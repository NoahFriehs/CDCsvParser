package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.Context
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** The top-bar eye: hides or shows every amount; the choice persists. */
@Composable
fun PrivacyToggle() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    IconButton(onClick = { setPrivacy(scope, context, !Privacy.hidden) }) {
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
fun setPrivacy(scope: CoroutineScope, context: Context, on: Boolean) {
    Privacy.set(on)
    scope.launch(Dispatchers.IO) {
        PreferenceHelper.setPrivacyMode(context, on)
        CoreService.repostForDisplay()
    }
}
