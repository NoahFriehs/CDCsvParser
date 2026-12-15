package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.nav.HISTORY_FILE_PATTERN
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The imported files (Compose): a row per file titled by its provider and
 * the days it covers, with an "In use" / "Not in use" label. A tap opens the
 * file; a long press starts the selection (Combine >= 2, Delete). A swipe
 * deletes - with an undo snackbar where the host has one ([undoDeletes]:
 * the file goes only when the snackbar times out), else after a confirm,
 * because the files in `files/` are the only copy of the user's data on
 * this device. Hosted by `HistoryDialog` / `HistoryScreen`, which own the
 * file operations and report the results to their caller.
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
     * File names pre-selected for the combined view (the badge re-open
     * passes the persisted selection filtered to files that exist); a
     * non-empty set opens in selection mode.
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
    /** A swipe deletes with an undo snackbar (the host shows one); false = a confirm dialog. */
    undoDeletes: Boolean = false,
    /** The number of selected rows, after every change. */
    onCheckedCount: (Int) -> Unit = {},
    /** Confirmed combined selection (in list order); the shell dismisses. */
    onSelectCombined: (List<java.io.File>) -> Unit,
    onSelect: (java.io.File) -> Unit,
    /** Called after a deletion (file already removed from disk). */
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
    var toConfirmDelete by remember { mutableStateOf<List<java.io.File>>(emptyList()) }
    var purgeToConfirm by remember { mutableStateOf(false) }
    var selectedNames by remember { mutableStateOf(initialSelected) }
    var selecting by remember { mutableStateOf(initialSelected.isNotEmpty()) }
    LaunchedEffect(selectedNames, selecting) { onCheckedCount(if (selecting) maxOf(selectedNames.size, 1) else 0) }

    val sdf = remember { SimpleDateFormat(HISTORY_FILE_PATTERN, Locale.getDefault()) }
    val display = remember { DateFormats.dayTimeFormat() }
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarHost.current
    val context = LocalContext.current
    val deletedText = stringResource(R.string.history_deleted)
    val undoText = stringResource(R.string.entry_undo)
    // The days each file covers, read off the main thread.
    val ranges by produceState(emptyMap<String, Pair<LocalDate, LocalDate>>(), initialFiles) {
        value = withContext(Dispatchers.IO) {
            initialFiles.mapNotNull { file ->
                runCatching { file.useLines { HistoryFileUtil.dateRange(it) } }.getOrNull()?.let { file.name to it }
            }.toMap()
        }
    }

    fun removeFromList(gone: Collection<java.io.File>) {
        val names = gone.mapTo(HashSet()) { it.name }
        files = files.filterNot { it.name in names }
        selectedNames = selectedNames - names
        if (selectedNames.isEmpty()) selecting = false
    }

    fun deleteNow(targets: List<java.io.File>) {
        val deleted = targets.filter { it.delete() }
        removeFromList(deleted)
        deleted.forEach(onDeleted)
        if (files.isEmpty()) onEmpty()
    }

    // A swipe with an undo: the row leaves at once, the file only when the
    // snackbar times out. Not the screen's scope: leaving the screen would
    // cancel it and the swiped file would be neither deleted nor restored.
    fun deleteWithUndo(file: java.io.File) {
        val before = files
        removeFromList(listOf(file))
        MainScope().launch {
            val result = snackbar?.showSnackbar(deletedText, actionLabel = undoText, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) {
                files = before.filter { it.exists() }
            } else if (file.delete()) {
                onDeleted(file)
                if (files.isEmpty()) onEmpty()
            }
        }
    }

    if (toConfirmDelete.isNotEmpty()) {
        val count = toConfirmDelete.size
        AlertDialog(
            onDismissRequest = { toConfirmDelete = emptyList() },
            title = { Text(pluralStringResource(R.plurals.history_delete_selected, count, count)) },
            text = { Text(stringResource(R.string.history_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val targets = toConfirmDelete
                        toConfirmDelete = emptyList()
                        deleteNow(targets)
                    },
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(android.R.string.ok)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { toConfirmDelete = emptyList() },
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
                        val deleted = onPurge(purgeCandidates)
                        if (deleted.isNotEmpty()) {
                            removeFromList(deleted)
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
        if (selecting) {
            // The contextual bar of the selection.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    selecting = false
                    selectedNames = emptySet()
                }) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.history_selection_end))
                }
                Text(
                    text = pluralStringResource(R.plurals.history_selected, selectedNames.size, selectedNames.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = { onSelectCombined(files.filter { it.name in selectedNames }) },
                    enabled = selectedNames.size >= 2,
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(R.string.history_combine)) }
                IconButton(
                    onClick = { toConfirmDelete = files.filter { it.name in selectedNames } },
                    enabled = selectedNames.isNotEmpty(),
                ) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.entry_delete))
                }
            }
        }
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
        itemsIndexed(files, key = { _, f -> f.name }) { index, file ->
            val isSelected = file.name in selectedNames
            val state = rememberDismissState()
            val title = rowTitle(providers[file.name], ranges[file.name], file.name, sdf, display)
            StaggeredListAppear(index, settleStartedAt) {
                SwipeToDismissBox(
                    state = state,
                    enableDismissFromStartToEnd = false,
                    enableDismissFromEndToStart = !selecting,
                    backgroundContent = {
                        BoxCenter(
                            background = MaterialTheme.colorScheme.errorContainer,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    onDismiss = {
                        scope.launch { state.reset() }
                        if (undoDeletes && snackbar != null) deleteWithUndo(file) else toConfirmDelete = listOf(file)
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                // Opaque: the swipe's delete background sits behind the row.
                                if (isSelected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                                        .compositeOver(MaterialTheme.colorScheme.surface)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                },
                            )
                            .combinedClickable(
                                onClick = {
                                    if (selecting) {
                                        selectedNames = if (isSelected) selectedNames - file.name else selectedNames + file.name
                                        if (selectedNames.isEmpty()) selecting = false
                                    } else {
                                        onSelect(file)
                                    }
                                },
                                onLongClick = {
                                    selecting = true
                                    selectedNames = selectedNames + file.name
                                },
                                onLongClickLabel = stringResource(R.string.history_select),
                            )
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selecting) {
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = null,
                                modifier = Modifier.padding(start = 8.dp),
                            )
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 16.dp),
                        ) {
                            Text(text = title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = listOf(
                                    stringResource(R.string.history_imported_at, importedAt(file.name, sdf, display)),
                                    formatSize(file.length()),
                                    file.name,
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (file.name in partialNames) {
                                // The partial-import marker: an error-toned
                                // chip (the data signal), not the row accent.
                                Spacer(Modifier.height(2.dp))
                                StatusLabel(
                                    stringResource(R.string.history_partial_imported),
                                    MaterialTheme.colorScheme.errorContainer,
                                    MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                        val inUse = file.name in inUseNames
                        StatusLabel(
                            text = stringResource(if (inUse) R.string.history_in_use else R.string.history_not_in_use),
                            background = if (inUse) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            content = if (inUse) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 16.dp),
                        )
                    }
                }
            }
        }
        }
    }
}

/** A small status label ("In use", "Partially imported"). */
@Composable
private fun StatusLabel(
    text: String,
    background: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = content,
        modifier = modifier
            .background(background, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/**
 * A row's title: the provider and the days the file covers ("BlockPit ·
 * 15 Mar – 20 Mar 2026"); the provider alone without days, the days alone
 * without a provider, the import time when neither is known.
 */
private fun rowTitle(
    provider: String?,
    range: Pair<LocalDate, LocalDate>?,
    fileName: String,
    sdf: SimpleDateFormat,
    display: DateFormat,
): String {
    val days = range?.let { (from, to) ->
        if (from == to) DateFormats.day(from) else DateFormats.day(from) + " – " + DateFormats.day(to)
    }
    return listOfNotNull(provider, days).joinToString(" · ").ifEmpty { importedAt(fileName, sdf, display) }
}

/** When the file was imported (its name is the import time). */
private fun importedAt(fileName: String, sdf: SimpleDateFormat, display: DateFormat): String {
    val raw = fileName.removeSuffix(".csv")
    return runCatching { sdf.parse(raw)?.let(display::format) }.getOrNull() ?: raw
}

@Composable
private fun BoxCenter(background: androidx.compose.ui.graphics.Color, tint: androidx.compose.ui.graphics.Color) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterEnd,
    ) {
        Icon(imageVector = Icons.Filled.Delete, contentDescription = null, tint = tint)
    }
}

/** A file size in decimal units ("1.2 MB"). */
private fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> String.format(Locale.US, "%.1f MB", bytes / 1_000_000.0)
    bytes >= 1_000 -> "${(bytes + 500) / 1_000} kB"
    else -> "$bytes B"
}
