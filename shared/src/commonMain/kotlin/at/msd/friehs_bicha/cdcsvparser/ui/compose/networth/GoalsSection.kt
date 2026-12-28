package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.GoalLine
import at.msd.friehs_bicha.cdcsvparser.app.GoalMetric
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goal_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_by_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_field_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_field_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_field_metric
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_field_target
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.goals_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EditableEntry
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EntryAmountRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EntryDialogCalls
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LabeledField
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SectionEmpty
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SectionHeader
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.decimalOf
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSaveOnce
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSheetSection
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.goalMetricLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** The dialog state: [initial] = null is an add, a parsed row is an edit. */
data class GoalDialogState(val initial: GoalLine?)

/**
 * The balance-sheet GOALS section of the net-worth screen: the
 * user-maintained targets are CORE-owned (the serde line is the
 * contract, the core computes the progress on the net-worth snapshot
 * and persists the sheet in its own save - the app builds and renders
 * lines only).
 */
@Composable
fun GoalsSection(onChanged: () -> Unit = {}) {

    // Hoisted before any coroutine lambda (stringResource is
    // composable-only).
    val title = stringResource(Res.string.goals_section)
    val help = stringResource(Res.string.goals_help)
    val addLabel = stringResource(Res.string.goals_add)
    val emptyText = stringResource(Res.string.goals_empty)

    val section = rememberSheetSection(GoalLine.KIND, GoalLine::parse, { it.id }, onChanged)
    val save = rememberSaveOnce()
    var dialog by remember { mutableStateOf<GoalDialogState?>(null) }
    val rows = section.rows

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = title, help = help, addLabel = addLabel, onAdd = { dialog = GoalDialogState(null) })
        if (rows.isEmpty()) {
            SectionEmpty(if (section.loaded) emptyText else stringResource(Res.string.tax_loading))
        } else {
            rows.forEach { row ->
                key(row.id) {
                    val raw = section.lineOf(row)
                    GoalEntryRow(
                        row = row,
                        onEdit = { dialog = GoalDialogState(row) },
                        onUndo = raw?.let(section::undoOf),
                        onDelete = { section.delete(row) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }

    val openDialog = dialog ?: return
    GoalDialog(state = openDialog, entry = EntryDialogCalls(section, save) { dialog = null })
}

@Composable
private fun GoalEntryRow(
    row: GoalLine,
    onEdit: () -> Unit,
    onDelete: suspend () -> Boolean?,
    onUndo: (suspend () -> Boolean?)?,
) {
    val byDate = row.targetDate?.let { stringResource(Res.string.goals_by_date, DateFormats.day(it)) }
    EditableEntry(name = row.label, onEdit = onEdit, onDelete = onDelete, onUndo = onUndo) {
        // As typed: the target is in EUR whatever the display currency is.
        EntryAmountRow(row.label, StringHelper.formatAmountToString(row.targetEur, 2, "EUR", false))
        val detail = buildString {
            append(stringResource(goalMetricLabelRes(row.metric)))
            byDate?.let {
                append(" \u00B7 ")
                append(it)
            }
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The add/edit dialog. Field validation is a thin app-side pre-check of
 * the same contract the core enforces (the core stays the source of
 * truth: a line the pre-check passes but the core rejects is reported
 * without losing the input).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalDialog(
    state: GoalDialogState,
    entry: EntryDialogCalls,
) {
    val labelPlaceholder = stringResource(Res.string.goals_field_label)
    val targetPlaceholder = stringResource(Res.string.goals_field_target)
    val datePlaceholder = stringResource(Res.string.goals_field_date)
    val metricPlaceholder = stringResource(Res.string.goals_field_metric)
    val saveLabel = stringResource(Res.string.goals_save)
    val cancelLabel = stringResource(Res.string.cancel)
    val invalidHint = stringResource(Res.string.goals_invalid)

    val initial = state.initial
    var label by remember(initial) { mutableStateOf(initial?.label ?: "") }
    var target by remember(initial) {
        mutableStateOf(initial?.targetEur?.let { TypedNumber.editText(it) } ?: "")
    }
    var date by remember(initial) { mutableStateOf(initial?.targetDate?.toString() ?: "") }
    var metric by remember(initial) {
        mutableStateOf(initial?.metric ?: GoalMetric.NetWorth)
    }
    var metricExpanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    fun clearFlag() {
        error = false
        entry.edited()
    }

    // One id per dialog: a save the core answered too late may still have landed.
    val id = remember(initial) { initial?.id ?: randomId() }
    AlertDialog(
        onDismissRequest = { if (!entry.saving) entry.dismiss() },
        title = { Text(stringResource(Res.string.goal_dialog_title)) },
        text = {
            Column(modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                LabeledField(
                    label = labelPlaceholder,
                    value = label,
                    onValueChange = {
                        label = it
                        clearFlag()
                    },
                    singleLine = true,
                )
                LabeledField(
                    label = targetPlaceholder,
                    value = target,
                    onValueChange = {
                        target = it
                        clearFlag()
                    },
                    numeric = true,
                )
                LabeledField(
                    label = datePlaceholder,
                    value = date,
                    onValueChange = {
                        date = it
                        clearFlag()
                    },
                    singleLine = true,
                )
                // The metric picker: the two core tokens, rendered from
                // the (en+de) string resources - the core is the
                // vocabulary owner, this is the display channel.
                val metricLabel = stringResource(goalMetricLabelRes(metric))
                ExposedDropdownMenuBox(
                    expanded = metricExpanded,
                    onExpandedChange = { metricExpanded = it },
                ) {
                    TextField(
                        value = metricLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(metricPlaceholder) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(metricExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = metricExpanded,
                        onDismissRequest = { metricExpanded = false },
                    ) {
                        GoalMetric.entries.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(stringResource(goalMetricLabelRes(entry))) },
                                onClick = {
                                    metric = entry
                                    metricExpanded = false
                                    clearFlag()
                                },
                            )
                        }
                    }
                }
                if (error) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = invalidHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (entry.coreRejected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(Res.string.goals_save_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !entry.saving,
                onClick = {
                    // The thin app-side pre-check of the core's contract,
                    // then the exact line the core parses.
                    if (label.isBlank() || !validNumber(target) || !validDate(date)) {
                        error = true
                    } else {
                        val line = GoalLine.buildLine(
                            id = id,
                            label = label.trim(),
                            targetEur = decimalOf(target) ?: 0.0,
                            targetDate = if (date.isBlank()) null else LocalDate.parse(date),
                            metric = metric,
                        )
                        entry.save(line)
                    }
                },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(saveLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = entry::dismiss, enabled = !entry.saving, modifier = Modifier.a11yTarget()) {
                Text(cancelLabel)
            }
        },
    )
}

/** A finite, non-negative decimal (the core's target contract). */
private fun validNumber(value: String): Boolean {
    if (value.isBlank()) return false
    val d = decimalOf(value) ?: return false
    return d.isFinite() && d >= 0.0
}

/** Blank (no date) or a real ISO wall-clock date (YYYY-MM-DD). */
private fun validDate(value: String): Boolean {
    if (value.isBlank()) return true
    return try {
        LocalDate.parse(value)
        true
    } catch (e: IllegalArgumentException) {
        false
    }
}

