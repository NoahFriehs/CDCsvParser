package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.ManualTxLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.util.UUID

/** The dialog state: [initial] = null is an add, a parsed row is an edit. */
data class ManualDialogState(val initial: ManualTxLine?)

/**
 * Manually entered transactions: CORE-owned entries (the core keeps them in
 * its save and mirrors them into the ledger, so every card, chart and list
 * counts them); the screen builds and renders lines only. Works without an
 * import - the first entry gives a manual-only user a ledger.
 */
@Composable
fun ManualScreen() {
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var dialog by remember { mutableStateOf<ManualDialogState?>(null) }
    var coreRejected by remember { mutableStateOf(false) }
    val rows = remember(lines) {
        lines.mapNotNull { ManualTxLine.parse(it) }.sortedByDescending { it.time }
    }

    suspend fun reload() {
        lines = withContext(Dispatchers.IO) { CoreService.manualLines() }
    }

    LaunchedEffect(Unit) { reload() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        // The top bar carries the title; the add action sits on its own row.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            OutlinedButton(
                onClick = { dialog = ManualDialogState(null) },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(R.string.assets_add))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.manual_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) {
            Text(
                text = stringResource(R.string.manual_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        rows.forEach { row ->
            ManualEntryRow(
                row = row,
                onEdit = { dialog = ManualDialogState(row) },
                onDelete = {
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { CoreService.manualDelete(row.id) }
                        if (ok) reload()
                    }
                },
            )
            HorizontalDivider()
        }
    }

    val openDialog = dialog ?: return
    ManualDialog(
        state = openDialog,
        coreRejected = coreRejected,
        onCoreRejectedChange = { coreRejected = it },
        onDismiss = {
            dialog = null
            coreRejected = false
        },
        onSave = { line ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) { CoreService.manualUpsert(line) }
                if (ok) {
                    dialog = null
                    coreRejected = false
                    reload()
                } else {
                    coreRejected = true
                }
            }
        },
    )
}

@Composable
private fun typeLabel(type: ManualTxLine.Type): String = stringResource(
    when (type) {
        ManualTxLine.Type.BUY -> R.string.manual_type_buy
        ManualTxLine.Type.SELL -> R.string.manual_type_sell
        ManualTxLine.Type.REWARD -> R.string.manual_type_reward
        ManualTxLine.Type.TRANSFER_IN -> R.string.manual_type_transfer_in
        ManualTxLine.Type.TRANSFER_OUT -> R.string.manual_type_transfer_out
        ManualTxLine.Type.SPEND -> R.string.manual_type_spend
    },
)

@Composable
private fun ManualEntryRow(row: ManualTxLine, onEdit: () -> Unit, onDelete: () -> Unit) {
    val what = if (row.type.isSpend) {
        row.symbol
    } else {
        StringHelper.formatAmountToString(row.amount, 8, row.symbol)
    }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "${typeLabel(row.type)} · $what",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = StringHelper.formatAmountToString(row.eur),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        Text(
            text = listOfNotNull(row.time.format(ManualTxLine.INPUT_FORMATTER), row.note).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onEdit, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.assets_edit))
            }
            TextButton(onClick = onDelete, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.assets_delete))
            }
        }
    }
}

/**
 * The add/edit dialog: a thin pre-check of the core's contract (the core
 * stays the validator - a line it rejects keeps the input and says so).
 */
@Composable
private fun ManualDialog(
    state: ManualDialogState,
    coreRejected: Boolean,
    onCoreRejectedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val initial = state.initial
    var type by remember(initial) { mutableStateOf(initial?.type ?: ManualTxLine.Type.BUY) }
    var time by remember(initial) {
        mutableStateOf((initial?.time ?: LocalDateTime.now()).format(ManualTxLine.INPUT_FORMATTER))
    }
    var symbol by remember(initial) { mutableStateOf(initial?.symbol ?: "") }
    var amount by remember(initial) {
        mutableStateOf(initial?.takeIf { !it.type.isSpend }?.amount?.let { LiabilityLine.formatDecimal(it) } ?: "")
    }
    var eur by remember(initial) { mutableStateOf(initial?.eur?.let { LiabilityLine.formatDecimal(it) } ?: "") }
    var note by remember(initial) { mutableStateOf(initial?.note ?: "") }
    var invalid by remember { mutableStateOf(false) }

    fun clearFlag() {
        invalid = false
        onCoreRejectedChange(false)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.manual_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ManualTxLine.Type.entries.forEach { t ->
                        FilterChip(
                            selected = t == type,
                            onClick = {
                                type = t
                                clearFlag()
                            },
                            label = { Text(typeLabel(t)) },
                        )
                    }
                }
                ManualField(stringResource(R.string.manual_field_time), time, { time = it; clearFlag() })
                ManualField(
                    stringResource(if (type.isSpend) R.string.manual_field_merchant else R.string.manual_field_symbol),
                    symbol,
                    { symbol = it; clearFlag() },
                )
                if (!type.isSpend) {
                    ManualField(
                        stringResource(R.string.manual_field_amount),
                        amount,
                        { amount = it; clearFlag() },
                        KeyboardType.Decimal,
                    )
                }
                ManualField(
                    stringResource(R.string.manual_field_eur),
                    eur,
                    { eur = it; clearFlag() },
                    KeyboardType.Decimal,
                )
                ManualField(stringResource(R.string.manual_field_note), note, { note = it; clearFlag() })
                if (invalid || coreRejected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(if (invalid) R.string.manual_invalid else R.string.assets_save_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val line = ManualTxLine.build(
                        id = initial?.id ?: UUID.randomUUID().toString(),
                        type = type,
                        time = time,
                        symbol = symbol,
                        amount = amount,
                        eur = eur,
                        note = note,
                    )
                    if (line == null) invalid = true else onSave(line)
                },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(R.string.assets_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                Text(stringResource(R.string.assets_cancel))
            }
        },
    )
}

@Composable
private fun ManualField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = Modifier.fillMaxWidth(),
    )
}
