package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_end_before_start
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_field_end
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_field_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_field_payment
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_field_principal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_field_rate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_field_start
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_per_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liabilities_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.liability_dialog_title
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** The dialog state: [initial] = null is an add, a parsed row is an edit. */
data class LiabilityDialogState(val initial: LiabilityLine?)

/**
 * The balance-sheet LIABILITIES section of the settings screen: the
 * user-maintained debt entries are CORE-owned (the serde line is the
 * contract, the core computes the current balance and persists the
 * sheet in its own save - the app builds and renders lines only).
 */
@Composable
fun LiabilitiesSection(onChanged: () -> Unit = {}) {

    // Hoisted before any coroutine lambda (stringResource is
    // composable-only).
    val title = stringResource(Res.string.liabilities_section)
    val help = stringResource(Res.string.liabilities_help)
    val addLabel = stringResource(Res.string.liabilities_add)
    val emptyText = stringResource(Res.string.liabilities_empty)
    val perMonth = stringResource(Res.string.liabilities_per_month)
    val totalLabel = stringResource(Res.string.liabilities_total)

    val section = rememberSheetSection(LiabilityLine.KIND, LiabilityLine::parse, { it.id }, onChanged, postReads = true)
    val save = rememberSaveOnce()
    var dialog by remember { mutableStateOf<LiabilityDialogState?>(null) }
    val rows = section.rows
    val total = remember(rows) { rows.sumOf { it.balanceEur ?: 0.0 } }

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(title = title, help = help, addLabel = addLabel, onAdd = { dialog = LiabilityDialogState(null) })
        if (rows.isEmpty()) {
            SectionEmpty(emptyText)
        } else {
            rows.forEach { row ->
                key(row.id) {
                    val raw = section.lineOf(row)
                    LiabilityEntryRow(
                        row = row,
                        perMonth = perMonth,
                        onEdit = { dialog = LiabilityDialogState(row) },
                        onUndo = raw?.let(section::undoOf),
                        onDelete = { section.delete(row) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            // The total outstanding balance, like the assets and stocks sections.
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
    LiabilityDialog(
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
private fun LiabilityEntryRow(
    row: LiabilityLine,
    perMonth: String,
    onEdit: () -> Unit,
    onDelete: suspend () -> Boolean?,
    onUndo: (suspend () -> Boolean?)?,
) {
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
                text = StringHelper.formatAmountToString(row.balanceEur ?: 0.0),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.rowValue(),
            )
        }
        val detail = buildString {
            // The display decimal format: "3,125 %" in German.
            append(TypedNumber.editText(row.annualRatePct)).append(" % p.a.")
            append(" \u00B7 ").append(DateFormats.day(row.start))
            row.end?.let { append(" \u00B7 ").append(DateFormats.day(it)) }
            row.monthlyPaymentEur?.let {
                append(" \u00B7 ")
                append(StringHelper.formatAmountToString(it))
                append(' ').append(perMonth)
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
@Composable
private fun LiabilityDialog(
    state: LiabilityDialogState,
    coreRejected: Boolean,
    onCoreRejectedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    saving: Boolean,
    onSave: (String) -> Unit,
) {
    val labelPlaceholder = stringResource(Res.string.liabilities_field_label)
    val principalPlaceholder = stringResource(Res.string.liabilities_field_principal)
    val ratePlaceholder = stringResource(Res.string.liabilities_field_rate)
    val startPlaceholder = stringResource(Res.string.liabilities_field_start)
    val endPlaceholder = stringResource(Res.string.liabilities_field_end)
    val paymentPlaceholder = stringResource(Res.string.liabilities_field_payment)
    val saveLabel = stringResource(Res.string.liabilities_save)
    val cancelLabel = stringResource(Res.string.cancel)
    val invalidHint = stringResource(Res.string.liabilities_invalid)

    val initial = state.initial
    var label by remember(initial) { mutableStateOf(initial?.label ?: "") }
    var principal by remember(initial) {
        mutableStateOf(initial?.principalEur?.let { TypedNumber.editText(it) } ?: "")
    }
    var rate by remember(initial) {
        mutableStateOf(initial?.annualRatePct?.let { TypedNumber.editText(it) } ?: "")
    }
    var start by remember(initial) { mutableStateOf(initial?.start?.toString() ?: "") }
    var end by remember(initial) { mutableStateOf(initial?.end?.toString() ?: "") }
    var payment by remember(initial) {
        mutableStateOf(initial?.monthlyPaymentEur?.let { TypedNumber.editText(it) } ?: "")
    }
    var error by remember { mutableStateOf<InvalidField?>(null) }

    fun clearFlag() {
        error = null
        onCoreRejectedChange(false)
    }

    // One id per dialog: a save the core answered too late may still have landed.
    val id = remember(initial) { initial?.id ?: randomId() }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.liability_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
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
                    label = principalPlaceholder,
                    value = principal,
                    onValueChange = {
                        principal = it
                        clearFlag()
                    },
                    numeric = true,
                )
                LabeledField(
                    label = ratePlaceholder,
                    value = rate,
                    onValueChange = {
                        rate = it
                        clearFlag()
                    },
                    numeric = true,
                )
                LabeledField(
                    label = startPlaceholder,
                    value = start,
                    onValueChange = {
                        start = it
                        clearFlag()
                    },
                    singleLine = true,
                )
                LabeledField(
                    label = endPlaceholder,
                    value = end,
                    onValueChange = {
                        end = it
                        clearFlag()
                    },
                    singleLine = true,
                )
                LabeledField(
                    label = paymentPlaceholder,
                    value = payment,
                    onValueChange = {
                        payment = it
                        clearFlag()
                    },
                    numeric = true,
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (error == InvalidField.DateOrder) stringResource(Res.string.liabilities_end_before_start) else invalidHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (coreRejected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(Res.string.liabilities_save_failed),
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
                    // core parses.
                    val fieldError = errorOf(label, principal, rate, start, end, payment)
                    if (fieldError != null) {
                        error = fieldError
                    } else {
                        val line = LiabilityLine.buildLine(
                            id = id,
                            label = label.trim(),
                            principalEur = decimalOf(principal) ?: 0.0,
                            annualRatePct = decimalOf(rate) ?: 0.0,
                            start = LocalDate.parse(start),
                            end = if (end.isBlank()) null else LocalDate.parse(end),
                            monthlyPaymentEur = if (payment.isBlank()) {
                                null
                            } else {
                                decimalOf(payment)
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
    principal: String,
    rate: String,
    start: String,
    end: String,
    payment: String,
): InvalidField? {
    if (label.isBlank()) return InvalidField.Label
    for (v in listOf(principal, rate)) {
        val d = decimalOf(v) ?: return InvalidField.Number
        if (!d.isFinite() || d < 0.0) return InvalidField.Number
    }
    val startDay = try {
        LocalDate.parse(start)
    } catch (e: IllegalArgumentException) {
        return InvalidField.Date
    }
    if (end.isNotBlank()) {
        val endDay = try {
            LocalDate.parse(end)
        } catch (e: IllegalArgumentException) {
            return InvalidField.Date
        }
        // The core refuses an end before the start; say which field, not "not accepted".
        if (endDay < startDay) return InvalidField.DateOrder
    }
    if (payment.isNotBlank()) {
        val d = decimalOf(payment) ?: return InvalidField.Number
        if (!d.isFinite() || d < 0.0) return InvalidField.Number
    }
    return null
}

/** The failing dialog field (the hint text points at the input as a whole). */
private enum class InvalidField { Label, Number, Date, DateOrder }

