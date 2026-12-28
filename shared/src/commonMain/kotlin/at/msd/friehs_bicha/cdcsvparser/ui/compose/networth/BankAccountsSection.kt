package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.BankAccount
import at.msd.friehs_bicha.cdcsvparser.app.BankBalanceLine
import at.msd.friehs_bicha.cdcsvparser.app.DepotCashLine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_basis_flow
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_basis_flow_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_basis_known
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_basis_orphan
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_dialog_amount
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_dialog_day
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_dialog_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_dialog_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_dialog_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_not_counted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.entry_delete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.utcDateMillis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.utcDateOf
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EditableEntry
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EntryAmountRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSheetSection
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/**
 * The bank accounts under the Net worth breakdown: each account's balance
 * and its basis - the statement's net flow, or a balance the user entered
 * for one day (the core's "BK" line; the core derives every other day).
 * An entered balance edits on tap and removes like any sheet entry.
 */
@Composable
fun BankAccountsSection(accounts: List<BankAccount>, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val section = rememberSheetSection(BankBalanceLine.KIND, BankBalanceLine::parse, { it.id }, onChanged)
    var editing by remember { mutableStateOf<Pair<String, BankBalanceLine?>?>(null) }
    val anchors = section.rows.associateBy { it.account }

    Column(modifier = Modifier.fillMaxWidth()) {
        accounts.forEach { account ->
            key(account.name) {
                val anchor = anchors[account.name]
                // An entered balance whose entry is not read yet: its dialog would open empty and overwrite it.
                val unread = anchor == null && account.anchored
                if (unread) {
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { EntryAmountRow(shownAccount(account.name), account.balance?.let { StringHelper.formatAmountToString(it) }) }
                } else if (anchor == null) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editing = account.name to null }
                            .padding(vertical = 8.dp),
                    ) {
                        EntryAmountRow(shownAccount(account.name), account.balance?.let { StringHelper.formatAmountToString(it) })
                        Detail(
                            stringResource(
                                tapText(Res.string.bank_basis_flow, Res.string.bank_basis_flow_pc),
                                account.firstDay?.let { DateFormats.day(it) } ?: "–",
                            ),
                        )
                    }
                } else {
                    EditableEntry(
                        name = shownAccount(account.name),
                        onEdit = { editing = account.name to anchor },
                        onDelete = { section.delete(anchor) },
                        onUndo = section.lineOf(anchor)?.let(section::undoOf),
                    ) {
                        EntryAmountRow(shownAccount(account.name), account.balance?.let { StringHelper.formatAmountToString(it) })
                        Detail(
                            stringResource(
                                Res.string.bank_basis_known,
                                DateFormats.day(anchor.day),
                                StringHelper.formatAmountToString(anchor.eur),
                            ),
                        )
                    }
                }
            }
        }
        // A balance kept for an account whose rows are gone: counted nowhere, removable.
        section.rows.filter { row -> accounts.none { it.name == row.account } }.forEach { orphan ->
            key(orphan.id) {
                EditableEntry(
                    name = shownAccount(orphan.account),
                    onEdit = { editing = orphan.account to orphan },
                    onDelete = { section.delete(orphan) },
                    onUndo = section.lineOf(orphan)?.let(section::undoOf),
                ) {
                    EntryAmountRow(shownAccount(orphan.account), null)
                    Detail(stringResource(if (DepotCashLine.depotOf(orphan.account) != null) Res.string.depot_cash_not_counted else Res.string.bank_basis_orphan))
                }
            }
        }
    }

    val (account, initial) = editing ?: return
    val isDepot = DepotCashLine.depotOf(account) != null
    BankBalanceDialog(
        initial = initial,
        coreRejected = section.coreRejected,
        onEdited = { section.coreRejected = false },
        onDismiss = {
            editing = null
            section.coreRejected = false
        },
        title = if (isDepot) stringResource(Res.string.depot_cash_dialog_title, shownAccount(account)) else stringResource(Res.string.bank_dialog_title),
        help = stringResource(if (isDepot) Res.string.depot_cash_dialog_help else Res.string.bank_dialog_help),
        onSave = { day, eur ->
            val line = BankBalanceLine(initial?.id ?: BankBalanceLine.idFor(account), account, day, eur).toLine()
            scope.launch { if (section.upsert(line) == true) editing = null }
        },
    )
}

/** A bank account by its name, a depot's cash by the depot's. */
@Composable
private fun shownAccount(account: String): String = DepotCashLine.depotOf(account)?.let { d -> sourceText(d) { stringResource(it) } } ?: account

@Composable
private fun Detail(text: String) {
    Text(text = text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BankBalanceDialog(
    initial: BankBalanceLine?,
    coreRejected: Boolean,
    /** The input changed: the core's refusal was of the old one. */
    onEdited: () -> Unit,
    onDismiss: () -> Unit,
    title: String = stringResource(Res.string.bank_dialog_title),
    help: String = stringResource(Res.string.bank_dialog_help),
    /** Takes the entry back; null = not offered here. */
    onDelete: (() -> Unit)? = null,
    onSave: (LocalDate, Double) -> Unit,
) {
    val today = remember { LocalDate.now() }
    var day by remember(initial) { mutableStateOf(initial?.day ?: today) }
    var amount by remember(initial) { mutableStateOf(initial?.eur?.let { TypedNumber.editText(it) } ?: "") }
    var invalid by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(help, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { picking = true }) {
                    Text(stringResource(Res.string.bank_dialog_day, DateFormats.day(day)))
                }
                TextField(
                    value = amount,
                    onValueChange = {
                        amount = it
                        invalid = false
                        onEdited()
                    },
                    label = { Text(stringResource(Res.string.bank_dialog_amount)) },
                    singleLine = true,
                    isError = invalid || coreRejected,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (invalid || coreRejected) {
                    Text(
                        stringResource(if (invalid) Res.string.bank_dialog_invalid else Res.string.assets_save_failed),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val eur = TypedNumber.parse(amount)?.takeIf { it.isFinite() }
                if (eur == null) invalid = true else onSave(day, eur)
            }) { Text(stringResource(Res.string.ok)) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(stringResource(Res.string.entry_delete)) }
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
            }
        },
    )

    if (picking) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = utcDateMillis(day),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcDateOf(utcTimeMillis) <= today
            },
        )
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { day = utcDateOf(it) }
                    onEdited()
                    picking = false
                }) { Text(stringResource(Res.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(Res.string.cancel)) } },
        ) { DatePicker(state = state) }
    }
}
