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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.app.StockHoldingLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.util.UUID

/** The dialog state: [initial] = null is an add, a parsed row is an edit. */
data class StockDialogState(val initial: StockHoldingLine?)

/**
 * The balance-sheet STOCKS section of the settings screen: the holdings
 * are CORE-owned (the serde line is the contract, the core persists them
 * in its own save and computes their value from the pushed quotes); the
 * section builds and renders lines only. A save starts the stock price
 * pass, and the rows re-read whenever the quote store changes.
 */
@Composable
fun SettingsStocksSection() {
    val scope = rememberCoroutineScope()

    val title = stringResource(R.string.stocks_section)
    val help = stringResource(R.string.stocks_help)
    val addLabel = stringResource(R.string.assets_add)
    val emptyText = stringResource(R.string.stocks_empty)
    val totalLabel = stringResource(R.string.assets_total)

    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var dialog by remember { mutableStateOf<StockDialogState?>(null) }
    var coreRejected by remember { mutableStateOf(false) }
    val priceVersion by StockPriceStore.version.collectAsState()

    val rows = remember(lines) { lines.mapNotNull { StockHoldingLine.parse(it) } }
    val total = remember(rows) { rows.sumOf { it.valueEur ?: 0.0 } }

    suspend fun reload() {
        lines = withContext(Dispatchers.IO) { CoreService.sheetLines(StockHoldingLine.KIND) }
    }

    // A new quote changes the core-computed value trailer: re-read.
    LaunchedEffect(priceVersion) { reload() }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            OutlinedButton(
                onClick = { dialog = StockDialogState(null) },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(addLabel)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = help,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (rows.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            rows.forEach { row ->
                StockEntryRow(
                    row = row,
                    onEdit = { dialog = StockDialogState(row) },
                    onDelete = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                CoreService.sheetDeleteEntry(StockHoldingLine.KIND + row.id)
                            }
                            if (ok) reload()
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(text = totalLabel, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = StringHelper.formatAmountToString(total),
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }
    }

    val openDialog = dialog ?: return
    StockDialog(
        state = openDialog,
        coreRejected = coreRejected,
        onCoreRejectedChange = { coreRejected = it },
        onDismiss = {
            dialog = null
            coreRejected = false
        },
        onSave = { line: String ->
            scope.launch {
                val ok = withContext(Dispatchers.IO) { CoreService.sheetUpsert(line) }
                if (ok) {
                    dialog = null
                    coreRejected = false
                    reload()
                    // A new ticker has no quote yet: fetch it now.
                    CoreService.launchStockPricePass()
                } else {
                    coreRejected = true
                }
            }
        },
    )
}

@Composable
private fun StockEntryRow(
    row: StockHoldingLine,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val editLabel = stringResource(R.string.assets_edit)
    val deleteLabel = stringResource(R.string.assets_delete)
    val noPrice = stringResource(R.string.stocks_no_price)
    val quantityText = stringResource(R.string.stocks_quantity, LiabilityLine.formatDecimal(row.quantity))
    val costText = row.costEur?.let {
        stringResource(R.string.stocks_cost, StringHelper.formatAmountToString(it))
    }
    val sinceText = row.since?.let { stringResource(R.string.stocks_since, it.toString()) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = row.label?.let { "${row.symbol} · $it" } ?: row.symbol,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = row.valueEur?.let { StringHelper.formatAmountToString(it) } ?: noPrice,
                style = MaterialTheme.typography.bodyLarge,
                color = if (row.valueEur == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
        Text(
            text = listOfNotNull(quantityText, costText, sinceText).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onEdit, modifier = Modifier.a11yTarget()) { Text(editLabel) }
            TextButton(onClick = onDelete, modifier = Modifier.a11yTarget()) { Text(deleteLabel) }
        }
    }
}

/**
 * The add/edit dialog: a thin pre-check of the core's contract (the core
 * stays the validator - a line it rejects keeps the input and says so).
 */
@Composable
private fun StockDialog(
    state: StockDialogState,
    coreRejected: Boolean,
    onCoreRejectedChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val initial = state.initial
    var symbol by remember(initial) { mutableStateOf(initial?.symbol ?: "") }
    var label by remember(initial) { mutableStateOf(initial?.label ?: "") }
    var quantity by remember(initial) {
        mutableStateOf(initial?.quantity?.let { LiabilityLine.formatDecimal(it) } ?: "")
    }
    var cost by remember(initial) {
        mutableStateOf(initial?.costEur?.let { LiabilityLine.formatDecimal(it) } ?: "")
    }
    var since by remember(initial) { mutableStateOf(initial?.since?.toString() ?: "") }
    var invalid by remember { mutableStateOf(false) }

    fun clearFlag() {
        invalid = false
        onCoreRejectedChange(false)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.stocks_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                StockField(
                    label = stringResource(R.string.stocks_field_symbol),
                    value = symbol,
                    onValueChange = {
                        symbol = it.uppercase().trim()
                        clearFlag()
                    },
                    capitalize = true,
                )
                StockField(
                    label = stringResource(R.string.stocks_field_label),
                    value = label,
                    onValueChange = {
                        label = it
                        clearFlag()
                    },
                )
                StockField(
                    label = stringResource(R.string.stocks_field_quantity),
                    value = quantity,
                    onValueChange = {
                        quantity = it
                        clearFlag()
                    },
                    keyboardType = KeyboardType.Decimal,
                )
                StockField(
                    label = stringResource(R.string.stocks_field_cost),
                    value = cost,
                    onValueChange = {
                        cost = it
                        clearFlag()
                    },
                    keyboardType = KeyboardType.Decimal,
                )
                StockField(
                    label = stringResource(R.string.stocks_field_since),
                    value = since,
                    onValueChange = {
                        since = it
                        clearFlag()
                    },
                    keyboardType = KeyboardType.Number,
                )
                if (invalid || coreRejected) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            if (invalid) R.string.stocks_invalid else R.string.assets_save_failed,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val line = buildStockLine(initial?.id, symbol, label, quantity, cost, since)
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

private val SINCE_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)

/** The dialog input as the core's set line; null = a field fails the pre-check. */
private fun buildStockLine(
    id: String?,
    symbol: String,
    label: String,
    quantity: String,
    cost: String,
    since: String,
): String? {
    if (!StockHoldingLine.isValidSymbol(symbol)) return null
    val qty = quantity.replace(',', '.').toDoubleOrNull() ?: return null
    if (!qty.isFinite() || qty <= 0.0) return null
    val costEur = if (cost.isBlank()) {
        null
    } else {
        cost.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 } ?: return null
    }
    val sinceDate = if (since.isBlank()) {
        null
    } else {
        try {
            LocalDate.parse(since.trim(), SINCE_FORMAT)
        } catch (e: DateTimeParseException) {
            return null
        }
    }
    return StockHoldingLine.buildLine(
        id = id ?: UUID.randomUUID().toString(),
        symbol = symbol,
        label = label.trim().ifEmpty { null },
        quantity = qty,
        costEur = costEur,
        since = sinceDate,
    )
}

@Composable
private fun StockField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalize: Boolean = false,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            capitalization = if (capitalize) KeyboardCapitalization.Characters else KeyboardCapitalization.None,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}
