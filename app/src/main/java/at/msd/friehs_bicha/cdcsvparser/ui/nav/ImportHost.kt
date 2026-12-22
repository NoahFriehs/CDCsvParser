package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusy
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.error_while_parsing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guides_picker_link
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_file_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_purged_count
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_blockpit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_cdc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_cdc_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_curve
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_kraken
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_unrecognized_count
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ExportGuideSheet
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportGuides
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.stringResource

/** The import entry points the shell hands to its destinations. */
class ImportActions(
    val pickFile: () -> Unit,
    val openHistory: () -> Unit,
    /** Re-imports one history file; false = the file is gone. */
    val importHistoryFile: (String) -> Unit,
    val importCombined: (List<String>) -> Unit,
    val onHistoryDeleted: () -> Unit,
    val onHistoryPurged: (Int) -> Unit,
)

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
    /** Shows the import history screen. */
    openHistory: () -> Unit,
    content: @Composable (ImportActions) -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    /** A picked file whose type neither its content nor an earlier pick decides. */
    var typeQuestion by remember { mutableStateOf<Pair<File, Boolean>?>(null) }
    /** The same, shown the mapping editor first (an unknown file is most likely a new format). */
    var mapping by remember { mutableStateOf<Pair<File, Boolean>?>(null) }
    val fileMissing = stringResource(Res.string.history_file_missing)
    val parseError = stringResource(Res.string.error_while_parsing)
    val historyDeleted = stringResource(Res.string.history_deleted)
    fun snack(message: String, long: Boolean = false) {
        scope.launch {
            snackbarHostState.showSnackbar(message, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }

    // Several files at once: one trade confirmation per order (flatex) adds up.
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        if (uris.isEmpty()) {
            showProgress(false)
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            var failed: String? = null
            // Reading a PDF's text and the type check (it joins the core
            // thread, busy during an import) run off the main thread.
            val picked = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val outcome = checkPick(
                        store = { ImportDispatch.storePicked(context, uri) },
                        undecided = ImportDispatch::typeUndecided,
                        discard = { file, dedup -> ImportDispatch.discardPick(context, file, dedup) },
                    )
                    when (outcome) {
                        is PickOutcome.Stored -> Triple(outcome.file, outcome.dedup, outcome.undecided)
                        PickOutcome.Busy -> {
                            CoreBusy.report()
                            null
                        }
                        is PickOutcome.Failed -> {
                            FileLog.e("ImportHost", "Error handling selected file: ${outcome.message}")
                            failed = outcome.message ?: parseError
                            null
                        }
                    }
                }
            }
            showProgress(false)
            failed?.let { snack(it, long = true) }
            val single = picked.singleOrNull()
            if (uris.size == 1 && single != null && single.third) {
                mapping = single.first to single.second
                return@launch
            }
            // An unknown file needs the mapping editor, which maps one file at a time.
            val unknown = picked.filter { it.third }
            unknown.forEach { (file, dedup) -> ImportDispatch.discardPick(context, file, dedup) }
            if (unknown.isNotEmpty()) {
                snack(getPluralString(Res.plurals.import_unrecognized_count, unknown.size, unknown.size), long = true)
            }
            val known = picked.filterNot { it.third }
            known.forEach { (file, dedup) -> ImportDispatch.importStored(context, file, dedup) }
            if (known.isNotEmpty()) onDispatched()
        }
    }

    content(
        ImportActions(
            pickFile = {
                showProgress(true)
                pickFiles.launch("*/*")
            },
            openHistory = openHistory,
            importHistoryFile = { name ->
                if (ImportDispatch.importHistoryFile(context, name)) onDispatched() else snack(fileMissing)
            },
            importCombined = { names ->
                if (ImportDispatch.importCombined(context, names)) onDispatched() else snack(fileMissing)
            },
            onHistoryDeleted = {
                ImportDispatch.refreshHistory(context)
                snack(historyDeleted)
            },
            onHistoryPurged = { count ->
                ImportDispatch.refreshHistory(context)
                scope.launch { snack(getPluralString(Res.plurals.history_purged_count, count, count)) }
            },
        ),
    )

    mapping?.let { (file, dedup) ->
        MappingHost(
            file = file,
            dedupNote = dedup,
            onDispatched = {
                mapping = null
                onDispatched()
            },
            onSupportedExport = {
                typeQuestion = file to dedup
                mapping = null
            },
            onDismiss = {
                mapping = null
                ImportDispatch.discardPick(context, file, dedup)
            },
        )
    }

    typeQuestion?.let { (file, dedup) ->
        ImportTypeDialog(
            onDismiss = {
                typeQuestion = null
                ImportDispatch.discardPick(context, file, dedup)
            },
            onPick = { type ->
                typeQuestion = null
                ImportDispatch.importStored(context, file, dedup, type)
                onDispatched()
            },
        )
    }
}

/** The import types a user can pick for a file the content does not decide. */
private val PICKABLE_TYPES = listOf(
    AppType.CdCsvParser to Res.string.import_type_cdc,
    AppType.CroCard to Res.string.import_type_cdc_card,
    AppType.CurveCard to Res.string.import_type_curve,
    AppType.Kraken to Res.string.import_type_kraken,
    AppType.BlockPit to Res.string.import_type_blockpit,
)

@Composable
private fun ImportTypeDialog(onDismiss: () -> Unit, onPick: (AppType) -> Unit) {
    var guide by remember { mutableStateOf<ExportSource?>(null) }
    guide?.let { ExportGuideSheet(start = it, onDismiss = { guide = null }) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.import_type_title)) },
        text = {
            Column {
                Text(
                    stringResource(Res.string.import_type_help),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                PICKABLE_TYPES.forEach { (type, label) ->
                    val name = stringResource(label)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onPick(type) }
                                .padding(vertical = 12.dp),
                        )
                        // Unsure which export it is: the guide says where each comes from.
                        ExportGuides.forType(type).firstOrNull()?.let { source ->
                            IconButton(onClick = { guide = source }) {
                                Icon(
                                    imageVector = Icons.Outlined.Info,
                                    contentDescription = stringResource(Res.string.guides_picker_link, name),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
        },
    )
}
