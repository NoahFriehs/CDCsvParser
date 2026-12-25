package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.AssetCategory
import at.msd.friehs_bicha.cdcsvparser.app.NonFinancialAssetLine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_category_art
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_category_collectible
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_category_commodity
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_category_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_category_real_estate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_category_vehicle
import at.msd.friehs_bicha.cdcsvparser.shared.resources.asset_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_field_category
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_field_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_field_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_field_value
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The dialog state: [initial] = null is an add, a parsed row is an edit. */
data class AssetDialogState(val initial: NonFinancialAssetLine?)

/**
 * The balance-sheet ASSETS section of the settings screen: the
 * user-maintained non-financial asset entries are CORE-owned (the serde
 * line is the contract, the core persists the sheet in its own save -
 * the app builds and renders lines only). The declared value is a PURE
 * STATIC number (the user updates it when it changes), so the section
 * shows the "last updated" stamp as the honesty signal and the total
 * (the sum of the declared values) as a read-only row.
 */
@Composable
fun AssetsSection(onChanged: () -> Unit = {}) {

    // Hoisted before any coroutine lambda (stringResource is
    // composable-only).
    val title = stringResource(Res.string.assets_section)
    val help = stringResource(Res.string.assets_help)
    val addLabel = stringResource(Res.string.assets_add)
    val emptyText = stringResource(Res.string.assets_empty)
    val totalLabel = stringResource(Res.string.assets_total)

    val section = rememberSheetSection(NonFinancialAssetLine.KIND, NonFinancialAssetLine::parse, { it.id }, onChanged, postReads = true)
    val save = rememberSaveOnce()
    var dialog by remember { mutableStateOf<AssetDialogState?>(null) }
    val rows = section.rows
    val total = remember(rows) { rows.sumOf { it.valueEur } }

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = title, help = help, addLabel = addLabel, onAdd = { dialog = AssetDialogState(null) })
        if (rows.isEmpty()) {
            SectionEmpty(emptyText)
        } else {
            rows.forEach { row ->
                key(row.id) {
                    val raw = section.lineOf(row)
                    AssetEntryRow(
                        row = row,
                        onEdit = { dialog = AssetDialogState(row) },
                        onUndo = raw?.let(section::undoOf),
                        onDelete = { section.delete(row) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            // The total (the sum of the declared values) - the
            // non-financial part of the later net-worth snapshot.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = totalLabel,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = StringHelper.formatAmountToString(total),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.rowValue(),
                )
            }
        }
    }

    val openDialog = dialog ?: return
    AssetDialog(
        state = openDialog,
        coreRejected = section.coreRejected,
        onCoreRejectedChange = { section.coreRejected = it },
        onDismiss = {
            dialog = null
            section.coreRejected = false
        },
        // A refused line keeps the dialog open with the input intact.
        saving = save.saving,
        onSave = { line: String -> save { if (section.upsert(line) == true) dialog = null } },
    )
}

@Composable
private fun AssetEntryRow(
    row: NonFinancialAssetLine,
    onEdit: () -> Unit,
    onDelete: suspend () -> Boolean?,
    onUndo: (suspend () -> Boolean?)?,
) {
    val categoryLabel = stringResource(categoryLabelRes(row.category))
    EditableEntry(name = row.label, onEdit = onEdit, onDelete = onDelete, onUndo = onUndo) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = row.label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = StringHelper.formatAmountToString(row.valueEur),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.rowValue(),
            )
        }
        val detail = buildString {
            append(categoryLabel)
            append(" \u00B7 ").append(DateFormats.dayTime(row.updated))
            row.note?.let { append(" \u00B7 ").append(it) }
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
private fun AssetDialog(
    state: AssetDialogState,
    coreRejected: Boolean,
    onCoreRejectedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    saving: Boolean,
    onSave: (String) -> Unit,
) {
    val labelPlaceholder = stringResource(Res.string.assets_field_label)
    val categoryPlaceholder = stringResource(Res.string.assets_field_category)
    val valuePlaceholder = stringResource(Res.string.assets_field_value)
    val notePlaceholder = stringResource(Res.string.assets_field_note)
    val saveLabel = stringResource(Res.string.assets_save)
    val cancelLabel = stringResource(Res.string.cancel)
    val invalidHint = stringResource(Res.string.assets_invalid)

    val initial = state.initial
    var label by remember(initial) { mutableStateOf(initial?.label ?: "") }
    var category by remember(initial) { mutableStateOf(initial?.category ?: AssetCategory.Other) }
    var categoryExpanded by remember { mutableStateOf(false) }
    var value by remember(initial) {
        mutableStateOf(initial?.valueEur?.let { TypedNumber.editText(it) } ?: "")
    }
    var note by remember(initial) { mutableStateOf(initial?.note ?: "") }
    var error by remember { mutableStateOf<AssetInvalidField?>(null) }

    fun clearFlag() {
        error = null
        onCoreRejectedChange(false)
    }

    // One id per dialog: a save the core answered too late may still have landed.
    val id = remember(initial) { initial?.id ?: randomId() }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.asset_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                AssetLabeledField(
                    label = labelPlaceholder,
                    value = label,
                    onValueChange = {
                        label = it
                        clearFlag()
                    },
                    singleLine = true,
                )
                // The category picker: the six core tokens, rendered from
                // the (en+de) string resources - the core is the
                // vocabulary owner, this is the display channel.
                val categoryLabel = stringResource(categoryLabelRes(category))
                ExposedDropdownMenuBox(
                    expanded = categoryExpanded,
                    onExpandedChange = { categoryExpanded = it },
                ) {
                    TextField(
                        value = categoryLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(categoryPlaceholder) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(categoryExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false },
                    ) {
                        AssetCategory.entries.forEach { entry ->
                            DropdownMenuItem(
                                text = { Text(stringResource(categoryLabelRes(entry))) },
                                onClick = {
                                    category = entry
                                    categoryExpanded = false
                                    clearFlag()
                                },
                            )
                        }
                    }
                }
                AssetLabeledField(
                    label = valuePlaceholder,
                    value = value,
                    onValueChange = {
                        value = it
                        clearFlag()
                    },
                    numeric = true,
                )
                AssetLabeledField(
                    label = notePlaceholder,
                    value = note,
                    onValueChange = {
                        note = it
                        clearFlag()
                    },
                    singleLine = true,
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = invalidHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (coreRejected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(Res.string.assets_save_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    // The thin app-side pre-check of the core's contract
                    // (which field to point at), then the exact line the
                    // core parses. The "updated" stamp is the user's
                    // action just now (local wall clock).
                    val fieldError = errorOf(label, value)
                    if (fieldError != null) {
                        error = fieldError
                    } else {
                        val line = NonFinancialAssetLine.buildLine(
                            id = id,
                            label = label.trim(),
                            category = category,
                            valueEur = decimalOf(value) ?: 0.0,
                            updated = LocalDateTime.now(),
                            note = if (note.isBlank()) {
                                null
                            } else {
                                note.trim()
                            },
                        )
                        onSave(line)
                    }
                },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(saveLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.a11yTarget()) {
                Text(cancelLabel)
            }
        },
    )
}

/** Which dialog field fails the pre-check (null = all valid). */
private fun errorOf(
    label: String,
    value: String,
): AssetInvalidField? {
    if (label.isBlank()) return AssetInvalidField.Label
    val d = decimalOf(value) ?: return AssetInvalidField.Number
    if (!d.isFinite() || d < 0.0) return AssetInvalidField.Number
    return null
}

/** The failing dialog field (the hint text points at the input as a whole). */
private enum class AssetInvalidField { Label, Number }

/**
 * The (en+de) string resource of a category token - the display channel
 * of the core-owned vocabulary (the serde tokens stay the tokens).
 */
private fun categoryLabelRes(category: AssetCategory): StringResource =
    when (category) {
        AssetCategory.RealEstate -> Res.string.asset_category_real_estate
        AssetCategory.Vehicle -> Res.string.asset_category_vehicle
        AssetCategory.Art -> Res.string.asset_category_art
        AssetCategory.Collectible -> Res.string.asset_category_collectible
        AssetCategory.Commodity -> Res.string.asset_category_commodity
        AssetCategory.Other -> Res.string.asset_category_other
    }

@Composable
private fun AssetLabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    numeric: Boolean = false,
    singleLine: Boolean = true,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Decimal else KeyboardType.Text),
        modifier = Modifier.fillMaxWidth(),
    )
}

