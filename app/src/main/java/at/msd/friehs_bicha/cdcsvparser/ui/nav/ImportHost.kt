package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import kotlinx.coroutines.launch

/** The import entry points the shell hands to its destinations. */
class ImportActions(val pickFile: () -> Unit, val openHistory: () -> Unit)

/**
 * Owns the SAF picker and the history dialog behind every import entry
 * point (the Overview app-bar action, the empty state, More → History).
 * [onDispatched] runs once an import started; the shell then shows the
 * overview, which follows the run through [ImportDispatch].
 */
@Composable
fun ImportHost(
    snackbarHostState: SnackbarHostState,
    showProgress: (Boolean) -> Unit,
    onDispatched: () -> Unit,
    content: @Composable (ImportActions) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var historyOpen by rememberSaveable { mutableStateOf(false) }
    val fileMissing = stringResource(R.string.history_file_missing)
    val parseError = stringResource(R.string.error_while_parsing)
    val historyDeleted = stringResource(R.string.history_deleted)
    fun snack(message: String, long: Boolean = false) {
        scope.launch {
            snackbarHostState.showSnackbar(message, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }

    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri == null) {
            showProgress(false)
            return@rememberLauncherForActivityResult
        }
        try {
            ImportDispatch.importPicked(context, uri)
            showProgress(false)
            onDispatched()
        } catch (e: Exception) {
            showProgress(false)
            FileLog.e("ImportHost", "Error handling selected file: $e")
            snack(e.message ?: parseError, long = true)
        }
    }

    content(
        ImportActions(
            pickFile = {
                showProgress(true)
                pickFile.launch("*/*")
            },
            openHistory = { historyOpen = true },
        ),
    )

    if (historyOpen) {
        HistoryDialog(
            prechecked = false,
            onDismiss = { historyOpen = false },
            onSelect = { name ->
                historyOpen = false
                if (ImportDispatch.importHistoryFile(context, name)) onDispatched() else snack(fileMissing)
            },
            onSelectCombined = { names ->
                historyOpen = false
                if (ImportDispatch.importCombined(context, names)) onDispatched() else snack(fileMissing)
            },
            onDeleted = {
                ImportDispatch.refreshHistory(context)
                snack(historyDeleted)
            },
            onPurged = { count ->
                ImportDispatch.refreshHistory(context)
                snack(resources.getQuantityString(R.plurals.history_purged_count, count, count))
            },
        )
    }
}
