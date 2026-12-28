package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_dest_detail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_recurring
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_rejected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_show_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_teach_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_unmatched
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_unmatched_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_unmatched_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_who_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_who_category
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_who_payments
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_who_payments_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.randomId
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The recipients the app has no category or link for; one answer covers all their payments, later ones too. */
@Composable
internal fun UnexplainedCard(data: FlowLines.Data, onChanged: () -> Unit) {
    val list = data.recipients
    if (list.isEmpty()) return
    var all by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<FlowLines.Recipient?>(null) }
    TaxCard(stringResource(Res.string.flows_unmatched)) {
        TaxNote(stringResource(tapText(Res.string.flows_unmatched_hint, Res.string.flows_unmatched_hint_pc)))
        (if (all) list else list.take(LIST_PREVIEW)).forEach { r ->
            TaxRow("${Privacy.maskFigures(r.name)}\n${detailOf(r)}", StringHelper.formatAmountToString(r.eur), onClick = { open = r })
        }
        if (!all && list.size > LIST_PREVIEW) TaxNote(stringResource(Res.string.flows_show_all, list.size)) { all = true }
    }
    open?.let { r ->
        val payments = remember(data, r) { data.unmatched.filter { it.recipient == r.name }.sortedByDescending { it.day } }
        RecipientDialog(r, payments, onDone = { open = null; onChanged() }, onDismiss = { open = null })
    }
}

@Composable
private fun detailOf(r: FlowLines.Recipient): String =
    pluralStringResource(Res.plurals.flows_dest_detail, r.payments, r.payments, DateFormats.day(r.firstDay), DateFormats.day(r.lastDay)) +
        if (r.recurring) " · " + stringResource(Res.string.flows_recurring) else ""

/**
 * The sheet lines of an answer for [r]: a spending category for its name, or
 * what its accounts are for. Both are entries other pages show and undo.
 */
internal fun answerLines(r: FlowLines.Recipient, category: String?, use: FlowLines.OwnUse?, id: String): List<String> = when {
    category != null -> listOf(SpendingLines.overrideLine(id, r.name, category))
    use != null -> r.ibans.map { FlowLines.ownAccountLine(FlowLines.ownId(it), it, "", use) }
    else -> emptyList()
}

@Composable
private fun RecipientDialog(r: FlowLines.Recipient, payments: List<FlowLines.Unmatched>, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var category by remember { mutableStateOf<String?>(null) }
    var use by remember { mutableStateOf<FlowLines.OwnUse?>(null) }
    var rejected by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    var single by remember { mutableStateOf<FlowLines.Unmatched?>(null) }
    single?.let {
        TeachDialog(it, onDone = onDone, onDismiss = { single = null })
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Privacy.maskFigures(r.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                Text(detailOf(r) + " · " + StringHelper.formatAmountToString(r.eur), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(Res.string.flows_who_category), style = MaterialTheme.typography.labelLarge)
                CategoryChips(category) {
                    category = it
                    use = null
                }
                if (r.ibans.isNotEmpty()) {
                    Text(stringResource(Res.string.flows_who_account), style = MaterialTheme.typography.labelLarge)
                    r.ibans.forEach { IbanLine(it) }
                    UseChoice(use, listOf(FlowLines.OwnUse.OWN, FlowLines.OwnUse.INVEST, FlowLines.OwnUse.CARD)) {
                        use = it
                        category = null
                    }
                }
                if (rejected) Text(stringResource(Res.string.flows_rejected), color = MaterialTheme.colorScheme.error)
                Text(stringResource(tapText(Res.string.flows_who_payments, Res.string.flows_who_payments_pc)), style = MaterialTheme.typography.labelLarge)
                (if (all) payments else payments.take(LIST_PREVIEW)).forEach { p ->
                    val purpose = p.purpose.takeIf { it.isNotEmpty() && it != r.name }?.let { "\n" + Privacy.maskFigures(it) }.orEmpty()
                    TaxRow(DateFormats.day(p.day) + purpose, StringHelper.formatAmountToString(p.eur), onClick = { single = p })
                }
                if (!all && payments.size > LIST_PREVIEW) TaxNote(stringResource(Res.string.flows_show_all, payments.size)) { all = true }
            }
        },
        confirmButton = {
            TextButton(
                enabled = category != null || use != null,
                onClick = {
                    val lines = answerLines(r, category, use, randomId())
                    scope.launch {
                        val ok = coreOrBusy { lines.map { CoreService.sheetUpsert(it) }.all { it } }
                        if (ok == true) onDone() else rejected = ok == false
                    }
                },
            ) { Text(stringResource(Res.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** One payment the app could not explain, and what the user says it is. */
@Composable
private fun TeachDialog(row: FlowLines.Unmatched, onDone: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.flows_teach_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                Text(Privacy.maskFigures(listOf(row.partner, row.purpose).filter { it.isNotEmpty() }.distinct().joinToString(" · ")))
                Text(DateFormats.day(row.day) + " · " + StringHelper.formatAmountToString(row.eur), style = MaterialTheme.typography.bodySmall)
                RulingChoices(row.bankKey, onDone)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
