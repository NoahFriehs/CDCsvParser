package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreFeed
import at.msd.friehs_bicha.cdcsvparser.wallet.Wallet

/**
 * Feeds [onPost] with the posts of [feed] while this destination is at least
 * STARTED — a destination under another one reacts to nothing (its side
 * effects, like joining the price-history pass with its own request, must
 * not compete with the screen on top). [cursor] lives in the destination's
 * ViewModel: on return it delivers only the posts that came in meanwhile.
 */
@Composable
fun <T : Any> CollectWhileStarted(feed: CoreFeed<T>, cursor: CoreFeed.Cursor, onPost: (T) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val latest = rememberUpdatedState(onPost)
    LaunchedEffect(feed, cursor, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            feed.collectSince(cursor) { latest.value(it) }
        }
    }
}

/**
 * The latest model post: every wallet (null before the first post, empty
 * without a model). A key for screens that read
 * the core once: after a cold start the saved model loads after the screen
 * can open, so a read keyed on this runs again when the model arrives (and
 * after an import or a wipe).
 */
@Composable
fun rememberModelPost(): List<Wallet>? = Core.allWalletsFeed.values.collectAsState(Core.allWalletsFeed.value).value
