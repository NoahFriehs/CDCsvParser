package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guides_picker_link
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_use_settings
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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_unreadable_count
import at.msd.friehs_bicha.cdcsvparser.shared.resources.import_unrecognized_count
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.ExportGuideSheet
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportGuides
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFilePicker
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/** The import entry points the shell hands to its destinations. */
class ImportActions(
    val pickFile: () -> Unit,
    val openHistory: () -> Unit,
    /** Re-imports one history file; false = the file is gone. */
    val importHistoryFile: (String) -> Unit,
    val importCombined: (List<String>) -> Unit,
    val onHistoryDeleted: (names: List<String>, announced: Boolean) -> Unit,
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
    val pick: PickViewModel = viewModel { PickViewModel() }
    val fileMissing = stringResource(Res.string.history_file_missing)
    val historyDeleted = stringResource(Res.string.history_deleted)
    fun snack(message: String, long: Boolean = false) {
        scope.launch {
            snackbarHostState.showSnackbar(message, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }

    // Several files at once: one trade confirmation per order (flatex) adds up.
    val pickFiles = rememberFilePicker { files ->
        pick.picked(files)
        showProgress(false)
    }
    // Shared files go the same way, behind a pick that is still read or asked about.
    val shared by SharedFiles.files.collectAsState()
    val free = !pick.reading && pick.question == null
    LaunchedEffect(shared, free) { if (free && shared.isNotEmpty()) pick.picked(SharedFiles.take()) }
    pick.result?.let { result ->
        LaunchedEffect(result) {
            if (result.failed > 0) snack(getPluralString(Res.plurals.import_unreadable_count, result.failed, result.failed), long = true)
            if (result.unknown > 0) snack(getPluralString(Res.plurals.import_unrecognized_count, result.unknown, result.unknown), long = true)
            if (result.copies > 0) snack(getString(Res.string.full_copy_use_settings), long = true)
            pick.consumed()
            if (result.started) onDispatched()
        }
    }
    if (pick.reading) ProgressDialog()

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
            onHistoryDeleted = { names, announced ->
                if (!announced) snack(historyDeleted)
                ImportDispatch.filesDeleted(names)
            },
            onHistoryPurged = { names ->
                scope.launch { snack(getPluralString(Res.plurals.history_purged_count, names.size, names.size)) }
                ImportDispatch.filesDeleted(names)
            },
        ),
    )

    val question = pick.question ?: return
    if (question.askType) {
        ImportTypeDialog(
            onDismiss = pick::cancel,
            onPick = { type ->
                pick.pickType(type)
                onDispatched()
            },
        )
    } else {
        MappingHost(
            file = question.file,
            dedupNote = question.dedup,
            draftId = question.draftId,
            onDispatched = {
                pick.answered()
                onDispatched()
            },
            onStoreFailed = { scope.launch { snack(getPluralString(Res.plurals.import_unreadable_count, 1, 1), long = true) } },
            onSupportedExport = pick::askType,
            onDismiss = pick::cancel,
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
                            HintIconButton(stringResource(Res.string.guides_picker_link, name), onClick = { guide = source }) {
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
