package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.AlertDirection
import at.msd.friehs_bicha.cdcsvparser.app.PriceAlertLine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_above
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_below
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_field_direction
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_field_symbol
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_field_threshold
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_no_symbols
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.decimalOf
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import org.jetbrains.compose.resources.stringResource

/**
 * The add/edit dialog. Field validation is a thin app-side pre-check of
 * the same contract the core enforces (the core stays the source of
 * truth: a line the pre-check passes but the core rejects is reported
 * without losing the input). Saving builds the line with fired = 0 -
 * creation and a user edit are BOTH a deliberate re-arm (the automaton
 * owns everything else).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PriceAlertDialog(
    state: AlertDialogState,
    heldSymbols: List<String>,
    /** ISIN to fund name. */
    names: Map<String, String>,
    coreRejected: Boolean,
    onCoreRejectedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    saving: Boolean,
    onSave: (String) -> Unit,
    /** The symbol a new alert starts with; null = the first held one. */
    startSymbol: String? = null,
) {
    val symbolPlaceholder = stringResource(Res.string.alerts_field_symbol)
    val directionPlaceholder = stringResource(Res.string.alerts_field_direction)
    val thresholdPlaceholder = stringResource(Res.string.alerts_field_threshold)
    val saveLabel = stringResource(Res.string.alerts_save)
    val cancelLabel = stringResource(Res.string.cancel)
    val invalidHint = stringResource(Res.string.alerts_invalid)
    val noSymbolsHint = stringResource(Res.string.alerts_no_symbols)

    val initial = state.initial
    // The held symbols; an edited alert on a symbol the core no longer
    // holds keeps its stale entry selectable (the core will simply skip
    // it until the user retargets or deletes it).
    val symbolOptions = remember(heldSymbols, initial) {
        val options = heldSymbols.toMutableList()
        initial?.symbol?.let { if (!options.contains(it)) options.add(0, it) }
        options
    }
    var symbol by remember(initial) {
        mutableStateOf(initial?.symbol ?: startSymbol ?: symbolOptions.firstOrNull() ?: "")
    }
    var direction by remember(initial) {
        mutableStateOf(initial?.direction ?: AlertDirection.Above)
    }
    var threshold by remember(initial) {
        mutableStateOf(initial?.thresholdEur?.let { TypedNumber.editText(it) } ?: "")
    }
    var symbolExpanded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    fun clearFlag() {
        error = false
        onCoreRejectedChange(false)
    }

    // One id per dialog: a save the core answered too late may still have landed.
    val id = remember(initial) { initial?.id ?: randomId() }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.alerts_dialog_title)) },
        text = {
            Column(modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                if (symbolOptions.isEmpty()) {
                    // No held symbols yet: an alert needs a price, the
                    // core has no state to price the alert against.
                    Text(
                        text = noSymbolsHint,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                ExposedDropdownMenuBox(
                    expanded = symbolExpanded,
                    onExpandedChange = { symbolExpanded = it },
                ) {
                    TextField(
                        value = Securities.label(symbol, names),
                        onValueChange = {},
                        readOnly = true,
                        enabled = symbolOptions.isNotEmpty(),
                        label = { Text(symbolPlaceholder) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(symbolExpanded) },
                        modifier = Modifier
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth(),
                    )
                    ExposedDropdownMenu(
                        expanded = symbolExpanded,
                        onDismissRequest = { symbolExpanded = false },
                    ) {
                        symbolOptions.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(Securities.label(option, names)) },
                                onClick = {
                                    symbol = option
                                    symbolExpanded = false
                                    clearFlag()
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                val aboveText = stringResource(Res.string.alert_direction_above)
                val belowText = stringResource(Res.string.alert_direction_below)
                Text(
                    text = directionPlaceholder,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = direction == AlertDirection.Above,
                        onClick = {
                            direction = AlertDirection.Above
                            clearFlag()
                        },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                        modifier = Modifier.a11yTarget(),
                    ) {
                        Text(aboveText)
                    }
                    SegmentedButton(
                        selected = direction == AlertDirection.Below,
                        onClick = {
                            direction = AlertDirection.Below
                            clearFlag()
                        },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                        modifier = Modifier.a11yTarget(),
                    ) {
                        Text(belowText)
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextField(
                    value = threshold,
                    onValueChange = {
                        threshold = it
                        clearFlag()
                    },
                    label = { Text(thresholdPlaceholder) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = invalidHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (coreRejected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(Res.string.alerts_save_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = symbolOptions.isNotEmpty() && !saving,
                onClick = {
                    // The thin app-side pre-check of the core's contract,
                    // then the exact line the core parses (fired = 0:
                    // creation or a deliberate re-arm by edit).
                    if (symbol.isBlank() || !validThreshold(threshold)) {
                        error = true
                    } else {
                        val line = PriceAlertLine.buildLine(
                            id = id,
                            symbol = symbol,
                            direction = direction,
                            thresholdEur = decimalOf(threshold) ?: 0.0,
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

/** A finite, non-negative decimal (the core's threshold contract). */
private fun validThreshold(value: String): Boolean {
    if (value.isBlank()) return false
    val d = decimalOf(value) ?: return false
    return d.isFinite() && d >= 0.0
}
