package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.guides_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_import_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_supported
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_file_open_24
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.ExportGuideSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.HistoryDialogContent
import at.msd.friehs_bicha.cdcsvparser.ui.display.providerLabel
import at.msd.friehs_bicha.cdcsvparser.util.ImportPrefs
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.lastModified
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.io.files.Path
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The upload history: pick an old upload to parse (single or combined), or
 * delete it (confirm-first — the files in `files/` are the only on-device
 * copy of the user's data). [prechecked] = the combined-badge re-open with
 * the persisted selection pre-checked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryDialog(
    prechecked: Boolean,
    onDismiss: () -> Unit,
    onSelect: (fileName: String) -> Unit,
    onSelectCombined: (fileNames: List<String>) -> Unit,
    /** The names of the files deleted, by a swipe, a selection or the purge. */
    onDeleted: (fileNames: List<String>) -> Unit,
) {
    val setup = rememberHistorySetup(prechecked)
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(Modifier.padding(top = 24.dp)) {
                Text(
                    text = stringResource(Res.string.history),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                HistoryDialogContent(
                    initialFiles = setup.files,
                    purgeCandidates = setup.purgeCandidates,
                    initialSelected = setup.initialSelected,
                    partialNames = setup.partialNames,
                    inUseNames = setup.inUseNames,
                    providers = rememberProviders(setup.files),
                    onSelectCombined = { files -> onSelectCombined(files.map { it.name }) },
                    onSelect = { file -> onSelect(file.name) },
                    onDeleted = { files, _ -> onDeleted(files.map { it.name }) },
                    onPurge = { candidates -> purge(candidates, onDeleted) },
                    // The list is empty now: nothing left to offer.
                    onEmpty = onDismiss,
                )
            }
        }
    }
}

/**
 * The imported files as a screen: the same list (tap = re-import, long press
 * = select for the combined view or a delete, swipe = delete with undo) with
 * the import action as its main button.
 */
@Composable
fun HistoryScreen(imports: ImportActions) {
    val setup = rememberHistorySetup(prechecked = false)
    var empty by remember { mutableStateOf(setup.files.isEmpty()) }
    var checked by remember { mutableIntStateOf(0) }
    var guidesOpen by remember { mutableStateOf(false) }
    if (guidesOpen) ExportGuideSheet(onDismiss = { guidesOpen = false })
    Scaffold(
        floatingActionButton = {
            // While rows are selected the selection bar holds the actions.
            if (checked == 0) {
                ExtendedFloatingActionButton(
                    onClick = imports.pickFile,
                    icon = { Icon(painterResource(Res.drawable.ic_file_open_24), contentDescription = null) },
                    text = { Text(stringResource(Res.string.history_import_file)) },
                )
            }
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            // What can be imported and how to get it, always in view (the
            // picker shows any file); the guides open in a sheet.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { guidesOpen = true }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.guides_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = stringResource(Res.string.history_supported),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (empty) {
                Text(
                    text = stringResource(Res.string.history_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
                return@Column
            }
            HistoryDialogContent(
                initialFiles = setup.files,
                purgeCandidates = setup.purgeCandidates,
                partialNames = setup.partialNames,
                inUseNames = setup.inUseNames,
                providers = rememberProviders(setup.files),
                modifier = Modifier.weight(1f),
                undoDeletes = true,
                backEndsSelection = true,
                onCheckedCount = { checked = it },
                onSelectCombined = { files -> imports.importCombined(files.map { it.name }) },
                onSelect = { file -> imports.importHistoryFile(file.name) },
                onDeleted = { files, announced -> imports.onHistoryDeleted(files.map { it.name }, announced) },
                onPurge = { candidates -> purge(candidates, imports.onHistoryPurged) },
                onEmpty = { empty = true },
            )
        }
    }
}

/** File name -> provider label, read off the main thread (the core reads each header). */
@Composable
private fun rememberProviders(files: List<Path>): Map<String, String> {
    val labels by produceState(emptyMap<String, String>(), files) {
        value = coreAnswer {
            files.mapNotNull { file -> providerLabel(CoreService.fileType(file.name))?.let { file.name to it } }
        }.associate { (name, label) -> name to getString(label) }
    }
    return labels
}

/** Deletes [candidates]; returns the files actually removed (rows already gone are no-ops). */
private fun purge(candidates: List<Path>, onPurged: (List<String>) -> Unit): List<Path> {
    val deleted = mutableListOf<Path>()
    candidates.forEach { file ->
        if (!file.exists()) return@forEach
        if (file.delete()) deleted.add(file)
        else FileLog.w("HistoryDialog", "Purge: could not delete ${file.name}")
    }
    if (deleted.isNotEmpty()) onPurged(deleted.map { it.name })
    return deleted
}

/**
 * Computed once per open: the clock stays out of the content composable and
 * the purge candidate list is fixed for the list's lifetime.
 */
@Composable
private fun rememberHistorySetup(prechecked: Boolean): HistorySetup {
    return remember {
        val fileList = ImportDispatch.listedFiles()
            .sortedByDescending { it.lastModified() }
        val existingNames = fileList.mapTo(HashSet()) { it.name }
        // Names no longer on disk fall out: the list never proposes a
        // selection the files do not back.
        val initialSelected = if (prechecked) {
            ImportPrefs.combinedSelection.filterTo(mutableSetOf()) { it in existingNames }
        } else {
            emptySet()
        }
        val partialNames = ImportPrefs.partialImportedFiles
            .filterTo(mutableSetOf()) { it in existingNames }
        HistorySetup(
            files = fileList,
            purgeCandidates = HistoryFileUtil.purgeCandidates(fileList, nowMs()),
            initialSelected = initialSelected,
            partialNames = partialNames,
            inUseNames = ImportPrefs.modelFiles.filterTo(mutableSetOf()) { it in existingNames },
        )
    }
}

private class HistorySetup(
    val files: List<Path>,
    val purgeCandidates: List<Path>,
    val initialSelected: Set<String>,
    val partialNames: Set<String>,
    val inUseNames: Set<String>,
)
