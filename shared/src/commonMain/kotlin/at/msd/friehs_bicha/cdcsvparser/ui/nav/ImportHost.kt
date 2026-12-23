package at.msd.friehs_bicha.cdcsvparser.ui.nav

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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_type_bitpanda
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
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFilePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.stringResource

/** The import entry points the shell hands to its destinations. */
class ImportActions(
    val pickFile: () -> Unit,
    val openHistory: () -> Unit,
    /** Re-imports one history file; false = the file is gone. */
    val importHistoryFile: (String) -> Unit,
    val importCombined: (List<String>) -> Unit,
    val onHistoryDeleted: (List<String>) -> Unit,
    val onHistoryPurged: (List<String>) -> Unit,
)

/**
 * Owns the file picker and the history dialog behind every import entry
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
    val scope = rememberCoroutineScope()
    /** A picked file whose type neither its content nor an earlier pick decides. */
    var typeQuestion by remember { mutableStateOf<Pair<Path, Boolean>?>(null) }
    /** The same, shown the mapping editor first (an unknown file is most likely a new format). */
    var mapping by remember { mutableStateOf<Pair<Path, Boolean>?>(null) }
    val fileMissing = stringResource(Res.string.history_file_missing)
    val parseError = stringResource(Res.string.error_while_parsing)
    val historyDeleted = stringResource(Res.string.history_deleted)
    fun snack(message: String, long: Boolean = false) {
        scope.launch {
            snackbarHostState.showSnackbar(message, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }

    // Several files at once: one trade confirmation per order (flatex) adds up.
    val pickFiles = rememberFilePicker { files ->
        if (files.isEmpty()) {
            showProgress(false)
            return@rememberFilePicker
        }
        scope.launch {
            var failed: String? = null
            // Reading a PDF's text and the type check (it joins the core
            // thread, busy during an import) run off the main thread.
            val picked = withContext(Dispatchers.IO) {
                files.mapNotNull { file ->
                    val outcome = checkPick(
                        store = { ImportDispatch.storePicked(file) },
                        undecided = ImportDispatch::typeUndecided,
                        discard = ImportDispatch::discardPick,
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
            if (files.size == 1 && single != null && single.third) {
                mapping = single.first to single.second
                return@launch
            }
            // An unknown file needs the mapping editor, which maps one file at a time.
            val unknown = picked.filter { it.third }
            unknown.forEach { (file, dedup) -> ImportDispatch.discardPick(file, dedup) }
            if (unknown.isNotEmpty()) {
                snack(getPluralString(Res.plurals.import_unrecognized_count, unknown.size, unknown.size), long = true)
            }
            val known = picked.filterNot { it.third }
            known.forEach { (file, dedup) -> ImportDispatch.importStored(file, dedup) }
            if (known.isNotEmpty()) onDispatched()
        }
    }

    content(
        ImportActions(
            pickFile = {
                showProgress(true)
                pickFiles()
            },
            openHistory = openHistory,
            importHistoryFile = { name ->
                if (ImportDispatch.importHistoryFile(name)) onDispatched() else snack(fileMissing)
            },
            importCombined = { names ->
                if (ImportDispatch.importCombined(names)) onDispatched() else snack(fileMissing)
            },
            onHistoryDeleted = { names ->
                snack(historyDeleted)
                scope.launch { ImportDispatch.filesDeleted(names) }
            },
            onHistoryPurged = { names ->
                scope.launch { snack(getPluralString(Res.plurals.history_purged_count, names.size, names.size)) }
                scope.launch { ImportDispatch.filesDeleted(names) }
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
                ImportDispatch.discardPick(file, dedup)
            },
        )
    }

    typeQuestion?.let { (file, dedup) ->
        ImportTypeDialog(
            onDismiss = {
                typeQuestion = null
                ImportDispatch.discardPick(file, dedup)
            },
            onPick = { type ->
                typeQuestion = null
                ImportDispatch.importStored(file, dedup, type)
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
    AppType.Bitpanda to Res.string.import_type_bitpanda,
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
