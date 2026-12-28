package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * One save of a dialog at a time: the core can take 30 s to answer (an
 * import holds it), and every further tap on Save would store another new
 * entry. The dialog disables its buttons while [saving].
 */
@Stable
class SaveOnce(private val scope: CoroutineScope) {
    var saving by mutableStateOf(false)
        private set

    operator fun invoke(save: suspend () -> Unit) {
        if (saving) return
        saving = true
        scope.launch {
            try {
                save()
            } finally {
                saving = false
            }
        }
    }
}

@Composable
fun rememberSaveOnce(): SaveOnce {
    val scope = rememberCoroutineScope()
    return remember { SaveOnce(scope) }
}
