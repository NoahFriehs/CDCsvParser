package at.msd.friehs_bicha.cdcsvparser.ui.compose.common

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.core_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_delete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_delete_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_delete_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_undo
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_undo_failed
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource

/** A list section's head: its title with the add button, the help text below. */
@Composable
fun SectionHeader(title: String?, help: String, addLabel: String, onAdd: () -> Unit, addEnabled: Boolean = true) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // No title where the top bar already names the screen.
        Text(text = title.orEmpty(), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        FilledTonalButton(
            onClick = onAdd,
            enabled = addEnabled,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.a11yTarget(),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text(addLabel)
        }
    }
    Spacer(Modifier.height(4.dp))
    Text(text = help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
}

/** An empty list: a quiet card instead of a bare line of text. */
@Composable
fun SectionEmpty(text: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
        )
    }
}

/** An entry's first line: its name and its amount; null = the name alone. */
@Composable
internal fun EntryAmountRow(name: String, amount: String?) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        amount?.let { Text(text = it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.rowValue()) }
    }
}

/** A list section's last line: the total of its entries. */
@Composable
internal fun SectionTotal(label: String, amount: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(text = amount, style = MaterialTheme.typography.titleSmall, modifier = Modifier.rowValue())
    }
}

/** The app's snackbar host for screens deep in the tree (swipe-delete undo); null in previews/tests. */
val LocalSnackbarHost = staticCompositionLocalOf<SnackbarHostState?> { null }

/** Shows [text] at once: a note about the last tap does not queue behind older ones. */
internal suspend fun SnackbarHostState.showNow(text: String) {
    currentSnackbarData?.dismiss()
    showSnackbar(text)
}

/**
 * One editable entry: a tap edits it. With [onUndo] a swipe deletes it at
 * once and the snackbar offers the undo (a screen reader gets a Delete
 * action instead of the gesture); without it the bin deletes it after a
 * confirm (the entries are hand-made; nothing else holds them).
 * [name] = the entry in the undo note: after two quick swipes the notes
 * queue, and each must say which entry its undo brings back.
 */
@Composable
fun EditableEntry(
    name: String,
    onEdit: () -> Unit,
    onDelete: suspend () -> Boolean?,
    onUndo: (suspend () -> Boolean?)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onUndo != null) {
        SwipeEntry(name, onEdit, onDelete, onUndo, content)
        return
    }
    var confirm by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(modifier = Modifier.weight(1f), content = content)
        HintIconButton(stringResource(Res.string.entry_delete), onClick = { confirm = true }) {
            Icon(
                Icons.Filled.Delete,
                contentDescription = stringResource(Res.string.entry_delete),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (confirm) {
        val snackbar = LocalSnackbarHost.current
        val deleteFailed = stringResource(Res.string.entry_delete_failed)
        ConfirmDialog(
            title = stringResource(Res.string.entry_delete_title),
            text = null,
            confirmLabel = stringResource(Res.string.entry_delete),
            // Not the row's scope: a deleted row leaves the composition.
            onConfirm = { MainScope().launch { if (onDelete() == false) snackbar?.showSnackbar(deleteFailed) } },
            onDismiss = { confirm = false },
        )
    }
}

/** The one surface of a section's card, so neighbours do not differ by accident. */
@Composable
internal fun sectionCardColor(): Color = MaterialTheme.colorScheme.surfaceContainer

@Composable
internal fun sectionCardColors(): CardColors = CardDefaults.cardColors(containerColor = sectionCardColor())

/** A full-width card with an optional title over its [content] rows, [spacing] apart. */
@Composable
fun TitledCard(title: String?, spacing: Dp = 6.dp, content: @Composable () -> Unit) {
    Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.pageCard().fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(spacing)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            content()
        }
    }
}

/**
 * A yes/no question. Either button closes it ([onDismiss]); [onConfirm]
 * runs after that. [destructive] colours the confirm label as an error.
 */
@Composable
fun ConfirmDialog(
    title: String?,
    text: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissLabel: String = stringResource(Res.string.cancel),
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = title?.let { { Text(it) } },
        text = text?.let { { Text(it) } },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) { Text(dismissLabel) }
        },
    )
}

/**
 * A swipe-to-dismiss state that is NOT saveable. The saveable default comes
 * back dismissed when an undo restores the row under the same list key, and
 * the box then fires its dismiss again - the undo deletes the row once more.
 */
@Composable
fun rememberDismissState(): SwipeToDismissBoxState {
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    return remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
}

@Composable
private fun SwipeEntry(
    name: String,
    onEdit: () -> Unit,
    onDelete: suspend () -> Boolean?,
    onUndo: suspend () -> Boolean?,
    content: @Composable ColumnScope.() -> Unit,
) {
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val deleted = stringResource(Res.string.entry_deleted, name)
    val undo = stringResource(Res.string.entry_undo)
    val deleteLabel = stringResource(Res.string.entry_delete)
    val busy = stringResource(Res.string.core_busy)
    val undoFailed = stringResource(Res.string.entry_undo_failed)
    val deleteFailed = stringResource(Res.string.entry_delete_failed)
    var deleting by remember { mutableStateOf(false) }
    val state = rememberDismissState()
    fun delete() {
        scope.launch { state.reset() }
        if (deleting) return
        deleting = true
        // Not the row's scope: the deleted row leaves the composition and
        // would cancel the snackbar (and its undo) with it. The undo runs in
        // the same coroutine, so it still lands after the screen was left.
        MainScope().launch {
            val gone = onDelete()
            deleting = false
            if (gone != true) {
                // Busy says so itself.
                if (gone == false) snackbar?.showSnackbar(deleteFailed)
                return@launch
            }
            val result = snackbar?.showSnackbar(deleted, actionLabel = undo, duration = SnackbarDuration.Long)
            if (result != SnackbarResult.ActionPerformed) return@launch
            when (onUndo()) {
                null -> snackbar.showSnackbar(busy)
                false -> snackbar.showSnackbar(undoFailed)
                true -> Unit
            }
        }
    }
    // One callback for the row's whole life: the box runs its dismiss again
    // whenever it gets a new one while the row still slides back.
    val currentDelete by rememberUpdatedState(::delete)
    val onDismiss = remember<(SwipeToDismissBoxValue) -> Unit> { { currentDelete() } }
    SwipeToDismissBox(
        state = state,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
            }
        },
        onDismiss = onDismiss,
    ) {
        PcDeleteOnHover(onDelete = ::delete) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(onClick = onEdit)
                    .padding(vertical = 8.dp)
                    .semantics {
                        customActions = listOf(CustomAccessibilityAction(deleteLabel) { delete(); true })
                    },
                content = content,
            )
        }
    }
}

/** The core's stamp ("2026-03-01T08:15:00") as day and time. */
internal fun isoStampText(iso: String): String = runCatching { DateFormats.dayTime(LocalDateTime.parse(iso)) }.getOrDefault(iso)

/** Opens a web link; where no app can, the address is shown instead of a crash. */
@Composable
internal fun rememberLinkOpener(): (String) -> Unit {
    val handler = LocalUriHandler.current
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    return { url ->
        runCatching { handler.openUri(url) }.onFailure { scope.launch { snackbar?.showSnackbar(url) } }
    }
}
