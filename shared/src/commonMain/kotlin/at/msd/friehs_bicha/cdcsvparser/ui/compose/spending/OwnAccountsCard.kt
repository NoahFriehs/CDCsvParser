package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_dest_detail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_found
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_found_change
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_found_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_found_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_found_links
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_ask
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_ask_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_ask_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_iban
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_iban_copied
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_iban_copy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_rejected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_card_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_invest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_invest_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_none_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_own
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_use_own_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_copy_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_copy_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EditableEntry
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSheetSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.showNow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberClipboard
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The user's other accounts with what each is for, and the ones the bank data suggests. */
@Composable
internal fun OwnAccountsCard(suggested: List<FlowLines.Suggested>, found: List<FlowLines.Found>, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val section = rememberSheetSection(FlowLines.OWN_KIND, FlowLines::parseOwnAccount, { it.id }, onChanged = onChanged)
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FlowLines.OwnAccount?>(null) }
    var refused by remember { mutableStateOf(false) }
    TaxCard(stringResource(Res.string.flows_own)) {
        SuggestedAccounts(suggested, refused) { lines ->
            scope.launch {
                section.upsertAll(lines)?.let { refused = !it }
                // Told in the list; the dialog has not asked yet.
                section.coreRejected = false
            }
        }
        FoundAccounts(found) { a, name ->
            editing = FlowLines.OwnAccount(FlowLines.ownId(a.iban), a.iban, name, FlowLines.OwnUse.INVEST)
        }
        TaxNote(stringResource(Res.string.flows_own_hint))
        section.rows.forEach { a ->
            key(a.id) {
                EditableEntry(
                    name = a.label.ifEmpty { a.iban },
                    onEdit = { editing = a },
                    onDelete = { section.delete(a) },
                    onUndo = section.lineOf(a)?.let(section::undoOf),
                ) {
                    if (a.label.isNotEmpty()) Text(a.label, style = MaterialTheme.typography.bodyLarge)
                    IbanLine(a.iban)
                    Text(stringResource(useLabel(a.use)), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        TaxNote(stringResource(Res.string.flows_own_add)) { adding = true }
    }
    val initial = editing
    if (!adding && initial == null) return
    fun close() {
        adding = false
        editing = null
    }
    OwnAccountDialog(
        initial = initial,
        coreRejected = section.coreRejected,
        onDismiss = {
            close()
            section.coreRejected = false
        },
        onSave = { iban, label, use ->
            val id = FlowLines.idAfterEdit(initial, iban)
            scope.launch {
                if (section.upsert(FlowLines.ownAccountLine(id, iban, label, use)) != true) return@launch
                // The IBAN was edited: the entry of the old one is no account any more.
                val old = section.rows.firstOrNull { it.id == initial?.id && it.id != id }
                if (old == null || section.delete(old) == true) close()
            }
        },
    )
}

/**
 * "Are these yours?": the accounts under one name, each with its choices. Only
 * [onSave] stores anything, and only the accounts with an answer.
 */
@Composable
fun SuggestedAccounts(
    suggested: List<FlowLines.Suggested>,
    refused: Boolean = false,
    initial: Map<String, FlowLines.OwnUse> = emptyMap(),
    onSave: (List<String>) -> Unit,
) {
    if (suggested.isEmpty()) return
    val uses = remember { mutableStateMapOf<String, FlowLines.OwnUse>().apply { putAll(initial) } }
    val labels = remember { mutableStateMapOf<String, String>() }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.flows_own_ask), style = MaterialTheme.typography.titleSmall)
        suggested.groupBy { it.name }.forEach { (name, accounts) ->
            Text(stringResource(Res.string.flows_own_ask_hint, name), style = MaterialTheme.typography.bodySmall)
            accounts.forEach { a ->
                key(a.iban) {
                    val detail = pluralStringResource(
                        Res.plurals.flows_dest_detail, a.rows, a.rows, DateFormats.day(a.firstDay), DateFormats.day(a.lastDay),
                    )
                    IbanLine(a.iban)
                    TaxRow(detail, StringHelper.formatAmountToString(a.outEur))
                    val use = uses[a.iban]
                    UseChoice(use) { uses[a.iban] = it }
                    if (use == FlowLines.OwnUse.INVEST || use == FlowLines.OwnUse.CARD) {
                        LabelField(labels[a.iban].orEmpty()) { labels[a.iban] = it }
                    }
                }
            }
        }
        if (refused) Text(stringResource(Res.string.flows_rejected), color = MaterialTheme.colorScheme.error)
        val answered = suggested.filter { it.iban in uses }
        TextButton(
            enabled = answered.isNotEmpty(),
            onClick = {
                onSave(
                    answered.map { a ->
                        val use = uses.getValue(a.iban)
                        // A name typed before the choice changed to one without the field.
                        val named = use == FlowLines.OwnUse.INVEST || use == FlowLines.OwnUse.CARD
                        FlowLines.ownAccountLine(FlowLines.ownId(a.iban), a.iban, if (named) labels[a.iban].orEmpty() else "", use)
                    },
                )
            },
        ) { Text(stringResource(Res.string.flows_own_ask_save)) }
    }
}

/** The accounts the core found by itself; [onChange] opens one with its depot's name to answer differently. */
@Composable
fun FoundAccounts(found: List<FlowLines.Found>, onChange: (FlowLines.Found, String) -> Unit) {
    if (found.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.flows_found), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(Res.string.flows_found_hint), style = MaterialTheme.typography.bodySmall)
        found.forEach { a ->
            key(a.iban) {
                val name = sourceText(a.depot) { stringResource(it) }
                val how = stringResource(if (a.inFile) Res.string.flows_found_file else Res.string.flows_found_links)
                val detail = pluralStringResource(
                    Res.plurals.flows_dest_detail, a.rows, a.rows, DateFormats.day(a.firstDay), DateFormats.day(a.lastDay),
                )
                TaxRow("$name\n$detail", StringHelper.formatAmountToString(a.outEur))
                IbanLine(a.iban)
                Text(how, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { onChange(a, name) }) { Text(stringResource(Res.string.flows_found_change)) }
            }
        }
    }
}

/** An IBAN with a button that copies it, to look it up in the bank's app. */
@Composable
internal fun IbanLine(iban: String) {
    val copy = rememberClipboard()
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(Res.string.flows_iban_copied)
    val failed = stringResource(Res.string.log_copy_failed)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(iban, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        HintIconButton(
            stringResource(Res.string.flows_iban_copy, iban),
            onClick = {
                val text = if (copy("IBAN", iban)) copied else failed
                scope.launch { snackbar?.showNow(text) }
            },
        ) {
            Icon(painterResource(Res.drawable.ic_copy_24), contentDescription = stringResource(Res.string.flows_iban_copy, iban))
        }
    }
}

/** What an account is for, with the meaning of the chosen one. */
@Composable
internal fun UseChoice(
    selected: FlowLines.OwnUse?,
    uses: List<FlowLines.OwnUse> = FlowLines.OwnUse.entries,
    onSelect: (FlowLines.OwnUse) -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        uses.forEach { use ->
            FilterChip(selected = use == selected, onClick = { onSelect(use) }, label = { Text(stringResource(useLabel(use))) })
        }
    }
    selected?.let { Text(stringResource(useHelp(it)), style = MaterialTheme.typography.bodySmall) }
}

@Composable
private fun LabelField(label: String, onChange: (String) -> Unit) {
    OutlinedTextField(value = label, onValueChange = onChange, label = { Text(stringResource(Res.string.flows_own_label)) }, singleLine = true)
}

internal fun useLabel(use: FlowLines.OwnUse): StringResource = when (use) {
    FlowLines.OwnUse.OWN -> Res.string.flows_use_own
    FlowLines.OwnUse.INVEST -> Res.string.flows_use_invest
    FlowLines.OwnUse.CARD -> Res.string.flows_use_card
    FlowLines.OwnUse.NONE -> Res.string.flows_use_none
}

private fun useHelp(use: FlowLines.OwnUse): StringResource = when (use) {
    FlowLines.OwnUse.OWN -> Res.string.flows_use_own_help
    FlowLines.OwnUse.INVEST -> Res.string.flows_use_invest_help
    FlowLines.OwnUse.CARD -> Res.string.flows_use_card_help
    FlowLines.OwnUse.NONE -> Res.string.flows_use_none_help
}

@Composable
private fun OwnAccountDialog(
    /** The account to change; null = a new one. */
    initial: FlowLines.OwnAccount?,
    coreRejected: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, FlowLines.OwnUse) -> Unit,
) {
    var iban by remember { mutableStateOf(initial?.iban.orEmpty()) }
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var use by remember { mutableStateOf(initial?.use ?: FlowLines.OwnUse.OWN) }
    val valid = FlowLines.normalizeIban(iban)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.flows_own_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = iban,
                    onValueChange = { iban = it },
                    label = { Text(stringResource(Res.string.flows_own_iban)) },
                    isError = iban.isNotBlank() && valid == null,
                    supportingText = if (iban.isNotBlank() && valid == null) {
                        { Text(stringResource(Res.string.flows_own_invalid)) }
                    } else {
                        null
                    },
                    singleLine = true,
                )
                LabelField(label) { label = it }
                UseChoice(use) { use = it }
                if (coreRejected) Text(stringResource(Res.string.flows_rejected), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = valid != null, onClick = { valid?.let { onSave(it, label, use) } }) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
