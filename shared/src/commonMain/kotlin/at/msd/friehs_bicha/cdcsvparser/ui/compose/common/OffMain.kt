package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [compute] for the screen, off the main thread: the first frame computes
 * in place, a change of [keys] recomputes on Dispatchers.Default while the
 * previous value stays shown (a price pass changes the inputs every few
 * hundred ms - recomputing in composition made the screen stutter).
 */
@Composable
fun <T> rememberOffMain(vararg keys: Any?, compute: () -> T): State<T> =
    produceState(remember { compute() }, *keys) {
        value = withContext(Dispatchers.Default) { compute() }
    }
