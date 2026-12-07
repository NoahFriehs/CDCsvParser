package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.nav.HISTORY_FILE_PATTERN
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Upload history list (Compose): pick an old upload to parse or delete
 * it — by swipe or the per-row button. Both ask for confirmation first,
 * because the files in `files/` are the only copy of the user's data on this
 * device. Hosted by `HistoryDialog`, which owns the file operations and
 * reports the results to its caller.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryDialogContent(
    initialFiles: List<java.io.File>,
    /** Applies to the list (a full screen gives it the remaining height). */
    modifier: Modifier = Modifier,
    /** The "older than 30 days" set, computed by the dialog at creation. */
    purgeCandidates: List<java.io.File>,
    /**
     * File names pre-checked for the combined view (the badge re-open
     * passes the persisted selection filtered to files that exist).
     */
    initialSelected: Set<String> = emptySet(),
    /**
     * File names whose import parse was cut by the parse budget (the host
     * prunes them against the files on disk). The row shows a small chip:
     * the import is only partially in the model.
     */
    partialNames: Set<String> = emptySet(),
    /** The files the data on screen was built from (marked "in use"). */
    inUseNames: Set<String> = emptySet(),
    /** File name -> its provider's label; a missing name shows none. */
    providers: Map<String, String> = emptyMap(),
    /** Shows the combined action only while rows are checked (the screen's FAB takes its place otherwise). */
    combinedOnlyWhenChecked: Boolean = false,
    /** The number of checked rows, after every change. */
    onCheckedCount: (Int) -> Unit = {},
    /** Confirmed combined selection (in list order); the shell dismisses. */
    onSelectCombined: (List<java.io.File>) -> Unit,
    onSelect: (java.io.File) -> Unit,
    /** Called after a confirmed deletion (file already removed from disk). */
    onDeleted: (java.io.File) -> Unit,
    /**
     * Confirmed purge of [purgeCandidates]: the host (`HistoryDialog`) runs the
     * deletion and returns the files ACTUALLY removed, so this list
     * updates from the truth (per-row failures drop out silently).
     */
    onPurge: (List<java.io.File>) -> List<java.io.File>,
    /** Called when the last file was deleted, so the shell can dismiss. */
    onEmpty: () -> Unit,
) {
    var files by remember { mutableStateOf(initialFiles) }
    var fileToConfirmDelete by remember { mutableStateOf<java.io.File?>(null) }
    var purgeToConfirm by remember { mutableStateOf(false) }
    // The per-row checkbox state (combined selection): toggling it never
    // imports - a row TAP still does a plain single-file re-import.
    var selectedNames by remember { mutableStateOf(initialSelected) }
    LaunchedEffect(selectedNames) { onCheckedCount(selectedNames.size) }

    val sdf = remember { SimpleDateFormat(HISTORY_FILE_PATTERN, Locale.getDefault()) }
    val display = remember { DateFormats.dayTimeFormat() }
    val scope = rememberCoroutineScope()

    val confirmFile = fileToConfirmDelete
    if (confirmFile != null) {
        AlertDialog(
            onDismissRequest = { fileToConfirmDelete = null },
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(stringResource(R.string.history_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        fileToConfirmDelete = null
                        if (confirmFile.delete()) {
                            files = files.filterNot { it.name == confirmFile.name }
                            selectedNames = selectedNames - confirmFile.name
                            onDeleted(confirmFile)
                            if (files.isEmpty()) onEmpty()
                        }
                    },
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { fileToConfirmDelete = null },
                    modifier = Modifier.a11yTarget(),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (purgeToConfirm) {
        AlertDialog(
            onDismissRequest = { purgeToConfirm = false },
            title = { Text(stringResource(R.string.history_purge_confirm_title)) },
            // The count is the one stated up front (candidates computed by
            // the host at dialog creation), not a live re-count.
            text = {
                Text(pluralStringResource(R.plurals.history_purge_confirm_message, purgeCandidates.size, purgeCandidates.size))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        purgeToConfirm = false
                        val deletedNames = onPurge(purgeCandidates).mapTo(HashSet()) { it.name }
                        if (deletedNames.isNotEmpty()) {
                            files = files.filterNot { it.name in deletedNames }
                            selectedNames = selectedNames - deletedNames
                            if (files.isEmpty()) onEmpty()
                        }
                    },
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { purgeToConfirm = false },
                    modifier = Modifier.a11yTarget(),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    // MOD 2.6: rows stagger in during the initial settle only.
    val settleStartedAt = rememberListSettleStart()
    // The purge action appears only strictly ABOVE the threshold (more
    // than 100 files); evaluated against the live list, so
    // in-dialog deletions that shrink it back to the threshold hide the
    // button again.
    val showPurge = files.size > HistoryFileUtil.PURGE_THRESHOLD
    Column(modifier = Modifier.fillMaxWidth()) {
        if (showPurge) {
            Text(
                text = stringResource(R.string.history_purge_all_old),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { purgeToConfirm = true }
                    .padding(horizontal = 24.dp, vertical = 8.dp)
                    .a11yTarget(),
            )
        }
        LazyColumn(modifier = modifier.fillMaxWidth()) {
        itemsIndexed(files) { index, file ->
            val isSelected = file.name in selectedNames
            val state = rememberSwipeToDismissBoxState()
            StaggeredListAppear(index, settleStartedAt) {
                SwipeToDismissBox(
                    state = state,
                    enableDismissFromStartToEnd = true,
                    enableDismissFromEndToStart = true,
                    backgroundContent = {
                        BoxCenter(
                            background = MaterialTheme.colorScheme.errorContainer,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    // A swipe asks like the delete icon does; the row slides
                    // back so a cancelled dialog leaves it in place.
                    onDismiss = {
                        fileToConfirmDelete = file
                        scope.launch { state.reset() }
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface)
                            .clickable { onSelect(file) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 16.dp),
                        ) {
                            Text(
                                text = displayFor(file.name, sdf, display),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = listOfNotNull(providers[file.name], "${file.name} (${formatSize(file.length())})")
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (file.name in inUseNames) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.history_in_use),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .background(
                                            MaterialTheme.colorScheme.primaryContainer,
                                            RoundedCornerShape(4.dp),
                                        )
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                            if (file.name in partialNames) {
                                // The partial-import marker: an error-toned
                                // chip (the data signal), not the row accent.
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.history_partial_imported),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier
                                        .background(
                                            MaterialTheme.colorScheme.errorContainer,
                                            RoundedCornerShape(4.dp),
                                        )
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { checked ->
                                selectedNames =
                                    if (checked) selectedNames + file.name else selectedNames - file.name
                            },
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .semantics { contentDescription = file.name },
                        )
                        IconButton(
                            onClick = { fileToConfirmDelete = file },
                            modifier = Modifier.a11yTarget(),
                        ) {
                            // Names the FILE in the announcement (a bare
                            // "delete" carried no context for a screen reader).
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = stringResource(R.string.a11y_delete_file, file.name),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        }
        // The combined action: enabled at >=2 checked rows (a one-file
        // "union" is just a plain re-import, which the row tap already is).
        if (!combinedOnlyWhenChecked || selectedNames.isNotEmpty()) {
            FilledTonalButton(
                onClick = { onSelectCombined(files.filter { it.name in selectedNames }) },
                enabled = selectedNames.size >= 2,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .a11yTarget(),
            ) {
                Text(stringResource(R.string.history_combined_open, selectedNames.size))
            }
        }
    }
}

@Composable
private fun BoxCenter(background: androidx.compose.ui.graphics.Color, tint: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun displayFor(fileName: String, sdf: SimpleDateFormat, display: DateFormat): String {
    val raw = fileName.removeSuffix(".csv")
    return runCatching { sdf.parse(raw)?.let(display::format) }.getOrNull() ?: raw
}

/** Same size formatting as the old dialog. */
private fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000 -> "${(bytes + 500) / 1_000} kB"
    else -> "$bytes B"
}
