package at.msd.friehs_bicha.cdcsvparser.ui.compose.importing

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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.general.HistoryFileUtil
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_delete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_undo
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_combine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_delete_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_delete_message
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_delete_selected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_imported_at
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_in_use
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_not_in_use
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_partial_imported
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_purge_all_old
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_purge_confirm_message
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_purge_confirm_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_select
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_selected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.history_selection_end
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CutText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcDeleteOnHover
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.StaggeredListAppear
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcRightClick
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcScrollBar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberDismissState
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberListSettleStart
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ImportDispatch
import at.msd.friehs_bicha.cdcsvparser.ui.nav.historyTimeOf
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.length
import at.msd.friehs_bicha.cdcsvparser.util.useLines
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.io.files.Path
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun HistoryDialogContent(
    initialFiles: List<Path>,
    /** Applies to the list (a full screen gives it the remaining height). */
    modifier: Modifier = Modifier,
    /** The "older than 30 days" set, computed by the dialog at creation. */
    purgeCandidates: List<Path>,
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
    /** Back ends a selection first (a screen); in a dialog Back closes the dialog. */
    backEndsSelection: Boolean = false,
    /** The number of selected rows, after every change. */
    onCheckedCount: (Int) -> Unit = {},
    /** Confirmed combined selection (in list order); the shell dismisses. */
    onSelectCombined: (List<Path>) -> Unit,
    onSelect: (Path) -> Unit,
    /** Called after a deletion (file already removed from disk). */
    /** [announced] = the undo note already said so. */
    onDeleted: (files: List<Path>, announced: Boolean) -> Unit,
    /**
     * Confirmed purge of [purgeCandidates]: the host (`HistoryDialog`) runs the
     * deletion and returns the files ACTUALLY removed, so this list
     * updates from the truth (per-row failures drop out silently).
     */
    onPurge: (List<Path>) -> List<Path>,
    /** Called when the last file was deleted, so the shell can dismiss. */
    onEmpty: () -> Unit,
) {
    // Every file the list opened with: an undo rebuilds from it, since the shown list already lacks an earlier swipe.
    val allFiles = remember { initialFiles }
    var files by remember { mutableStateOf(allFiles) }
    var toConfirmDelete by remember { mutableStateOf<List<Path>>(emptyList()) }
    var purgeToConfirm by remember { mutableStateOf(false) }
    var selectedNames by remember { mutableStateOf(initialSelected) }
    var selecting by remember { mutableStateOf(initialSelected.isNotEmpty()) }
    LaunchedEffect(selectedNames, selecting) { onCheckedCount(if (selecting) maxOf(selectedNames.size, 1) else 0) }

    fun endSelection() {
        selecting = false
        selectedNames = emptySet()
    }
    BackHandler(backEndsSelection && selecting) { endSelection() }

    val snackbar = LocalSnackbarHost.current
    val undoText = stringResource(Res.string.entry_undo)
    val deleteFailed = stringResource(Res.string.history_delete_failed)
    // The days each file covers, read off the main thread.
    val ranges by produceState(emptyMap<String, Pair<LocalDate, LocalDate>>(), initialFiles) {
        value = withContext(Dispatchers.IO) {
            initialFiles.mapNotNull { file ->
                runCatching { file.useLines { HistoryFileUtil.dateRange(it) } }.getOrNull()?.let { file.name to it }
            }.toMap()
        }
    }

    // Titles two files share, the swiped-away ones included: their undo notes may still queue.
    val sharedTitles = remember(initialFiles, providers, ranges) {
        initialFiles.groupingBy { rowTitle(providers[it.name], ranges[it.name], it.name) }.eachCount().filterValues { it > 1 }.keys
    }

    fun removeFromList(gone: Collection<Path>) {
        val names = gone.mapTo(HashSet()) { it.name }
        files = files.filterNot { it.name in names }
        selectedNames = selectedNames - names
        if (selectedNames.isEmpty()) selecting = false
    }

    fun deleteNow(targets: List<Path>) {
        val deleted = targets.filter { it.delete() }
        removeFromList(deleted)
        if (deleted.isNotEmpty()) onDeleted(deleted, false)
        if (files.isEmpty() && ImportDispatch.pendingDeletes.isEmpty) onEmpty()
    }

    // A swipe with an undo: the row leaves at once, the file only when the
    // snackbar times out. Not the screen's scope: leaving the screen would
    // cancel it and the swiped file would be neither deleted nor restored.
    fun deleteWithUndo(file: Path, deletedText: String) {
        removeFromList(listOf(file))
        val pending = ImportDispatch.pendingDeletes
        pending.add(file.name)
        // Only its own file: another swiped one has an undo of its own.
        fun bringBack() {
            files = withRestored(allFiles, files, file).filter { it.exists() }
        }
        MainScope().launch {
            // Bounded: with its host gone (a theme change recreates the screen) the snackbar never answers.
            val result = withTimeoutOrNull(UNDO_LIMIT_MS) {
                snackbar?.showSnackbar(deletedText, actionLabel = undoText, duration = SnackbarDuration.Long)
            }
            if (result == SnackbarResult.ActionPerformed) {
                pending.callOff(file.name)
                bringBack()
            } else if (pending.due(file.name)) {
                if (file.delete()) {
                    removeFromList(listOf(file))
                    onDeleted(listOf(file), true)
                } else {
                    bringBack()
                    snackbar?.showSnackbar(deleteFailed)
                }
                if (files.isEmpty() && pending.isEmpty) onEmpty()
            }
        }
    }

    if (toConfirmDelete.isNotEmpty()) {
        val count = toConfirmDelete.size
        val targets = toConfirmDelete
        ConfirmDialog(
            title = pluralStringResource(Res.plurals.history_delete_selected, count, count),
            text = stringResource(Res.string.history_delete_message),
            confirmLabel = stringResource(Res.string.ok),
            onConfirm = { deleteNow(targets) },
            onDismiss = { toConfirmDelete = emptyList() },
        )
    }

    if (purgeToConfirm) {
        ConfirmDialog(
            title = stringResource(Res.string.history_purge_confirm_title),
            // The count is the one stated up front (candidates computed by
            // the host at dialog creation), not a live re-count.
            text = pluralStringResource(Res.plurals.history_purge_confirm_message, purgeCandidates.size, purgeCandidates.size),
            confirmLabel = stringResource(Res.string.ok),
            onConfirm = {
                val deleted = onPurge(purgeCandidates)
                if (deleted.isNotEmpty()) {
                    removeFromList(deleted)
                    if (files.isEmpty() && ImportDispatch.pendingDeletes.isEmpty) onEmpty()
                }
            },
            onDismiss = { purgeToConfirm = false },
        )
    }

    // Rows stagger in during the initial settle only.
    val settleStartedAt = rememberListSettleStart()
    // The purge action appears only strictly ABOVE the threshold (more
    // than 100 files); evaluated against the live list, so
    // in-dialog deletions that shrink it back to the threshold hide the
    // button again.
    val showPurge = files.size > HistoryFileUtil.PURGE_THRESHOLD && purgeCandidates.isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth()) {
        if (selecting) {
            SelectionBar(
                count = selectedNames.size,
                onEnd = ::endSelection,
                onCombine = { onSelectCombined(files.filter { it.name in selectedNames }) },
                onDelete = { toConfirmDelete = files.filter { it.name in selectedNames } },
            )
        }
        if (showPurge) {
            PurgeLink { purgeToConfirm = true }
        }
        val listState = rememberLazyListState()
        LazyColumn(state = listState, modifier = modifier.fillMaxWidth().pcScrollBar(listState)) {
            itemsIndexed(files, key = { _, f -> f.name }) { index, file ->
                val isSelected = file.name in selectedNames
                val title = rowTitle(providers[file.name], ranges[file.name], file.name)
                val deletedText = stringResource(Res.string.entry_deleted, undoName(title, title in sharedTitles, file.name))
                fun delete() {
                    if (undoDeletes && snackbar != null) deleteWithUndo(file, deletedText) else toConfirmDelete = listOf(file)
                }
                StaggeredListAppear(index, settleStartedAt) {
                    SwipeFileRow(swipes = !selecting, onDelete = ::delete) {
                        HistoryRow(
                            file = file,
                            title = title,
                            selecting = selecting,
                            isSelected = isSelected,
                            partial = file.name in partialNames,
                            inUse = file.name in inUseNames,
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
                        )
                    }
                }
            }
        }
    }
}

/** Deletes every file older than the limit, after a confirm. */
@Composable
private fun PurgeLink(onClick: () -> Unit) {
    Text(
        text = stringResource(Res.string.history_purge_all_old),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 8.dp)
            .a11yTarget(),
    )
}

/** A row that a swipe (on a PC a button on hover) deletes; it springs back, the list takes it out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeFileRow(swipes: Boolean, onDelete: () -> Unit, content: @Composable () -> Unit) {
    val state = rememberDismissState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = swipes,
        backgroundContent = {
            BoxCenter(
                background = MaterialTheme.colorScheme.errorContainer,
                tint = MaterialTheme.colorScheme.onErrorContainer,
            )
        },
        modifier = Modifier.fillMaxWidth(),
        onDismiss = {
            scope.launch { state.reset() }
            onDelete()
        },
    ) {
        PcDeleteOnHover(enabled = swipes, onDelete = onDelete) {
            content()
        }
    }
}

/** The contextual bar of a selection of [count] files. */
@Composable
private fun SelectionBar(count: Int, onEnd: () -> Unit, onCombine: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HintIconButton(stringResource(Res.string.history_selection_end), onClick = onEnd) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.history_selection_end))
        }
        Text(
            text = pluralStringResource(Res.plurals.history_selected, count, count),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = onCombine,
            enabled = count >= 2,
            modifier = Modifier.a11yTarget(),
        ) { Text(stringResource(Res.string.history_combine)) }
        HintIconButton(
            stringResource(Res.string.entry_delete),
            onClick = onDelete,
            enabled = count > 0,
        ) {
            Icon(Icons.Filled.Delete, contentDescription = stringResource(Res.string.entry_delete))
        }
    }
}

/** One imported file; opaque, because the swipe's delete background sits behind it. */
@Composable
private fun HistoryRow(
    file: Path,
    title: String,
    selecting: Boolean,
    isSelected: Boolean,
    partial: Boolean,
    inUse: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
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
                onClick = onClick,
                onLongClick = onLongClick,
                onLongClickLabel = stringResource(Res.string.history_select),
            )
            .pcRightClick(onLongClick)
            .semantics { if (selecting) selected = isSelected }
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
            CutText(
                text = listOf(
                    stringResource(Res.string.history_imported_at, importedAt(file.name)),
                    formatSize(file.length()),
                    file.name,
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (partial) {
                // The partial-import marker: an error-toned
                // chip (the data signal), not the row accent.
                Spacer(Modifier.height(2.dp))
                StatusLabel(
                    stringResource(Res.string.history_partial_imported),
                    MaterialTheme.colorScheme.errorContainer,
                    MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
        StatusLabel(
            text = stringResource(if (inUse) Res.string.history_in_use else Res.string.history_not_in_use),
            background = if (inUse) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
            content = if (inUse) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp),
        )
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
): String {
    val days = range?.let { (from, to) ->
        if (from == to) DateFormats.day(from) else DateFormats.day(from) + " – " + DateFormats.day(to)
    }
    return listOfNotNull(provider, days).joinToString(" · ").ifEmpty { importedAt(fileName) }
}

/** The list after an undo of [file], in the order of [all] (the full list, not the one at the swipe): it and what is still [shown], nothing else that was swiped away. */
internal fun <T> withRestored(all: List<T>, shown: List<T>, file: T): List<T> = all.filter { it == file || it in shown }

/** A swiped file in its undo note: the row's title, with the import time where another row reads the same. */
internal fun undoName(title: String, sameTitle: Boolean, fileName: String): String =
    if (sameTitle && title != importedAt(fileName)) "$title (${importedAt(fileName)})" else title

/** When the file was imported (its name is the import time). */
private fun importedAt(fileName: String): String =
    historyTimeOf(fileName)?.let { DateFormats.dayTime(it) } ?: fileName.removeSuffix(".csv")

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

/** Several swipes queue their snackbars, ten seconds each. */
private const val UNDO_LIMIT_MS = 5 * 60_000L

/** A file size in decimal units ("1.2 MB"). */
private fun formatSize(bytes: Long): String = when {
    bytes >= 1_000_000 -> Fmt.fixed(bytes / 1_000_000.0, 1, Fmt.languageTag()) + " MB"
    bytes >= 1_000 -> "${(bytes + 500) / 1_000} kB"
    else -> "$bytes B"
}
