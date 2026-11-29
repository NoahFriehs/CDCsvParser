package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.HistoryDialogContent
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import java.io.File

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
    onDeleted: () -> Unit,
    onPurged: (count: Int) -> Unit,
) {
    val context = LocalContext.current
    // Computed once per open: the clock stays out of the content composable
    // and the purge candidate list is fixed for the dialog's lifetime.
    val setup = remember {
        val fileList = (context.filesDir.listFiles() ?: emptyArray())
            .filter { it.name.endsWith(".csv") && it.isFile }
            .sortedByDescending { it.lastModified() }
        val existingNames = fileList.mapTo(HashSet()) { it.name }
        // Names no longer on disk fall out: the dialog never proposes a
        // selection the files do not back.
        val initialSelected = if (prechecked) {
            PreferenceHelper.getCombinedSelection(context).filterTo(mutableSetOf()) { it in existingNames }
        } else {
            emptySet()
        }
        val partialNames = PreferenceHelper.getPartialImportedFiles(context)
            .filterTo(mutableSetOf()) { it in existingNames }
        HistorySetup(
            files = fileList,
            purgeCandidates = HistoryFileUtil.purgeCandidates(fileList, System.currentTimeMillis()),
            initialSelected = initialSelected,
            partialNames = partialNames,
        )
    }
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = AlertDialogDefaults.shape,
            color = AlertDialogDefaults.containerColor,
            tonalElevation = AlertDialogDefaults.TonalElevation,
        ) {
            Column(Modifier.padding(top = 24.dp)) {
                Text(
                    text = stringResource(R.string.history),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                HistoryDialogContent(
                    initialFiles = setup.files,
                    purgeCandidates = setup.purgeCandidates,
                    initialSelected = setup.initialSelected,
                    partialNames = setup.partialNames,
                    onSelectCombined = { files -> onSelectCombined(files.map { it.name }) },
                    onSelect = { file -> onSelect(file.name) },
                    onDeleted = { onDeleted() },
                    onPurge = { candidates ->
                        // Rows already removed in-dialog are no-ops, not errors.
                        val deleted = mutableListOf<File>()
                        candidates.forEach { file ->
                            if (!file.exists()) return@forEach
                            if (file.delete()) deleted.add(file)
                            else FileLog.w("HistoryDialog", "Purge: could not delete ${file.name}")
                        }
                        if (deleted.isNotEmpty()) onPurged(deleted.size)
                        deleted
                    },
                    // The list is empty now: nothing left to offer.
                    onEmpty = onDismiss,
                )
            }
        }
    }
}

private class HistorySetup(
    val files: List<File>,
    val purgeCandidates: List<File>,
    val initialSelected: Set<String>,
    val partialNames: Set<String>,
)
