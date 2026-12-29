package at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions

import androidx.compose.runtime.saveable.rememberSaveable
import at.msd.friehs_bicha.cdcsvparser.core.manualDelete
import at.msd.friehs_bicha.cdcsvparser.core.manualLines
import at.msd.friehs_bicha.cdcsvparser.core.manualUpsert
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EditableEntry
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EntryAmountRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SectionEmpty
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.SectionHeader
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSaveOnce
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.ManualTxLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_eur
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_isin
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_merchant
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_shares
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_symbol
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_field_time
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_stock_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_buy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_reward
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_sell
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_spend
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_stock
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_stock_buy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_stock_sell
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_transfer_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.manual_type_transfer_out
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.format
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The dialog state: [initial] = null is an add, a parsed row is an edit. */
data class ManualDialogState(val initial: ManualTxLine?)

/**
 * Manually entered transactions: CORE-owned entries (the core keeps them in
 * its save and mirrors them into the ledger, so every card, chart and list
 * counts them); the screen builds and renders lines only. Works without an
 * import - the first entry gives a manual-only user a ledger.
 */
@Composable
fun ManualScreen(
    /** The entry whose dialog opens with the page, once; "" = none. */
    entryId: String = "",
) {
    val save = rememberSaveOnce()
    // null = not read yet (a long import holds the core): no "nothing here".
    var lines by remember { mutableStateOf<List<String>?>(null) }
    var dialog by remember { mutableStateOf<ManualDialogState?>(null) }
    var coreRejected by remember { mutableStateOf(false) }
    // Each with its own line: an undo writes it back unchanged.
    val rows = remember(lines) {
        lines.orEmpty().mapNotNull { line -> ManualTxLine.parse(line)?.let { it to line } }.sortedByDescending { it.first.time }
    }

    suspend fun reload() {
        lines = coreAnswer { CoreService.manualLines() }
    }

    LaunchedEffect(rememberModelPost()) { reload() }
    var toOpen by rememberSaveable { mutableStateOf(entryId) }
    LaunchedEffect(lines) {
        if (toOpen.isEmpty() || lines == null) return@LaunchedEffect
        rows.firstOrNull { it.first.id == toOpen }?.let { dialog = ManualDialogState(it.first) }
        toOpen = ""
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .pcVerticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        // The top bar carries the title.
        SectionHeader(
            title = null,
            help = stringResource(Res.string.manual_help),
            addLabel = stringResource(Res.string.assets_add),
            onAdd = { dialog = ManualDialogState(null) },
        )
        if (rows.isEmpty()) {
            SectionEmpty(stringResource(if (lines == null) Res.string.tax_loading else Res.string.manual_empty))
        }
        rows.forEach { (row, raw) ->
            key(row.id) {
                ManualEntryRow(
                    row = row,
                    onEdit = { dialog = ManualDialogState(row) },
                    onUndo = {
                        val ok = coreOrBusy { CoreService.manualUpsert(raw) }
                        if (ok == true) reload()
                        ok
                    },
                    onDelete = { coreOrBusy { CoreService.manualDelete(row.id) }.also { if (it == true) reload() } },
                )
                HorizontalDivider()
            }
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
        saving = save.saving,
        onSave = { line ->
            save {
                val ok = coreOrBusy { CoreService.manualUpsert(line) } ?: return@save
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

/** The new-entry dialog on its own (the Activity tab's add button); [onDone] after a save or a cancel. */
@Composable
fun ManualAddDialog(onDone: () -> Unit) {
    val save = rememberSaveOnce()
    var coreRejected by remember { mutableStateOf(false) }
    ManualDialog(
        state = ManualDialogState(null),
        coreRejected = coreRejected,
        onCoreRejectedChange = { coreRejected = it },
        onDismiss = onDone,
        saving = save.saving,
        onSave = { line ->
            save {
                val ok = coreOrBusy { CoreService.manualUpsert(line) } ?: return@save
                if (ok) onDone() else coreRejected = true
            }
        },
    )
}

@Composable
private fun typeLabel(type: ManualTxLine.Type): String = stringResource(typeLabelRes(type))

internal fun typeLabelRes(type: ManualTxLine.Type): StringResource =
    when (type) {
        ManualTxLine.Type.BUY -> Res.string.manual_type_buy
        ManualTxLine.Type.SELL -> Res.string.manual_type_sell
        ManualTxLine.Type.REWARD -> Res.string.manual_type_reward
        ManualTxLine.Type.TRANSFER_IN -> Res.string.manual_type_transfer_in
        ManualTxLine.Type.TRANSFER_OUT -> Res.string.manual_type_transfer_out
        ManualTxLine.Type.SPEND -> Res.string.manual_type_spend
    }

@Composable
private fun rowLabel(row: ManualTxLine): String = when {
    row.isStock && row.type == ManualTxLine.Type.SELL -> stringResource(Res.string.manual_type_stock_sell)
    row.isStock -> stringResource(Res.string.manual_type_stock_buy)
    else -> typeLabel(row.type)
}

@Composable
private fun ManualEntryRow(row: ManualTxLine, onEdit: () -> Unit, onDelete: suspend () -> Boolean?, onUndo: (suspend () -> Boolean?)?) {
    val what = if (row.type.isSpend) {
        row.symbol
    } else {
        StringHelper.formatAmountToString(row.amount, 8, row.symbol)
    }
    val title = "${rowLabel(row)} · $what"
    EditableEntry(name = title, onEdit = onEdit, onDelete = onDelete, onUndo = onUndo) {
        EntryAmountRow(title, StringHelper.formatAmountToString(row.eur))
        Text(
            text = listOfNotNull(DateFormats.dayTime(row.time), row.note?.let(Privacy::maskFigures)).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
    saving: Boolean,
    onSave: (String) -> Unit,
) {
    val initial = state.initial
    var type by remember(initial) { mutableStateOf(initial?.type ?: ManualTxLine.Type.BUY) }
    var time by remember(initial) {
        mutableStateOf((initial?.time ?: LocalDateTime.now()).format(ManualTxLine.INPUT_FORMATTER))
    }
    var symbol by remember(initial) { mutableStateOf(initial?.symbol ?: "") }
    var amount by remember(initial) {
        mutableStateOf(initial?.takeIf { !it.type.isSpend }?.amount?.let { TypedNumber.editText(it) } ?: "")
    }
    var eur by remember(initial) { mutableStateOf(initial?.eur?.let { TypedNumber.editText(it) } ?: "") }
    var note by remember(initial) { mutableStateOf(initial?.note ?: "") }
    // A stock / ETF trade is a BUY or SELL of an ISIN, entered per share.
    var stock by remember(initial) { mutableStateOf(initial?.isStock == true) }
    var sell by remember(initial) { mutableStateOf(initial?.type == ManualTxLine.Type.SELL) }
    var price by remember(initial) {
        mutableStateOf(initial?.takeIf { it.isStock }?.pricePerShare?.let { TypedNumber.editText(it) } ?: "")
    }
    var invalid by remember { mutableStateOf(false) }

    fun clearFlag() {
        invalid = false
        onCoreRejectedChange(false)
    }

    // One id per dialog: a save the core answered too late may still have landed.
    val id = remember(initial) { initial?.id ?: randomId() }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(Res.string.manual_dialog_title)) },
        text = {
            Column(modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManualTxLine.Type.entries.forEach { t ->
                        FilterChip(
                            selected = !stock && t == type,
                            onClick = {
                                type = t
                                stock = false
                                clearFlag()
                            },
                            label = { Text(typeLabel(t)) },
                        )
                    }
                    FilterChip(
                        selected = stock,
                        onClick = {
                            stock = true
                            clearFlag()
                        },
                        label = { Text(stringResource(Res.string.manual_type_stock)) },
                    )
                }
                if (stock) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !sell,
                            onClick = { sell = false; clearFlag() },
                            label = { Text(stringResource(Res.string.manual_type_buy)) },
                        )
                        FilterChip(
                            selected = sell,
                            onClick = { sell = true; clearFlag() },
                            label = { Text(stringResource(Res.string.manual_type_sell)) },
                        )
                    }
                    ManualField(stringResource(Res.string.manual_field_time), time, { time = it; clearFlag() })
                    ManualField(stringResource(Res.string.manual_field_isin), symbol, { symbol = it; clearFlag() })
                    ManualField(
                        stringResource(Res.string.manual_field_shares),
                        amount,
                        { amount = it; clearFlag() },
                        KeyboardType.Decimal,
                    )
                    ManualField(
                        stringResource(Res.string.manual_field_price),
                        price,
                        { price = it; clearFlag() },
                        KeyboardType.Decimal,
                    )
                    ManualField(stringResource(Res.string.manual_field_note), note, { note = it; clearFlag() })
                    if (invalid || coreRejected) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(if (invalid) Res.string.manual_stock_invalid else Res.string.assets_save_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                } else {
                    ManualField(stringResource(Res.string.manual_field_time), time, { time = it; clearFlag() })
                    ManualField(
                        stringResource(if (type.isSpend) Res.string.manual_field_merchant else Res.string.manual_field_symbol),
                        symbol,
                        { symbol = it; clearFlag() },
                    )
                    if (!type.isSpend) {
                        ManualField(
                            stringResource(Res.string.manual_field_amount),
                            amount,
                            { amount = it; clearFlag() },
                            KeyboardType.Decimal,
                        )
                    }
                    ManualField(
                        stringResource(Res.string.manual_field_eur),
                        eur,
                        { eur = it; clearFlag() },
                        KeyboardType.Decimal,
                    )
                    ManualField(stringResource(Res.string.manual_field_note), note, { note = it; clearFlag() })
                    if (invalid || coreRejected) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(if (invalid) Res.string.manual_invalid else Res.string.assets_save_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    val line = if (stock) {
                        ManualTxLine.buildStock(id, sell, time, symbol, amount, price, note)
                    } else {
                        ManualTxLine.build(
                            id = id,
                            type = type,
                            time = time,
                            symbol = symbol,
                            amount = amount,
                            eur = eur,
                            note = note,
                        )
                    }
                    if (line == null) invalid = true else onSave(line)
                },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(Res.string.assets_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.cancel))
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
