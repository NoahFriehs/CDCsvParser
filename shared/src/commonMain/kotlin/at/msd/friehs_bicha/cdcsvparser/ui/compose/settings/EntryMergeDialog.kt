package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.AlertDirection
import at.msd.friehs_bicha.cdcsvparser.app.AssetCategory
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.GoalMetric
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.InstrumentKind
import at.msd.friehs_bicha.cdcsvparser.app.ManualTxLine
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.core.EntryMerge
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.instrument_coin
import at.msd.friehs_bicha.cdcsvparser.shared.resources.instrument_security
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_dim_country
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_dim_region
import at.msd.friehs_bicha.cdcsvparser.shared.resources.lookthrough_dim_sector
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_added
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_asked
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_file
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kept
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_a
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_ak
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_al
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_bg
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_bk
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_cm
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_dd
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_fi
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_fl
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_fs
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_g
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_gi
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_l
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_ma
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_mp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_oa
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_qw
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_t
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_to
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_tp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_kind_w
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_mine
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_newer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_no_match
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_rate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_take
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_unwanted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_unwanted_show
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_payment
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_neu_first
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.alertDirectionLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.kindLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.number
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.assetCategoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.kindLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.useLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.kindLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions.typeLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.goalMetricLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Which entries of a copy to take: new ones are ticked, of two different ones the one here is chosen. */
@Composable
internal fun EntryMergeDialog(plan: EntryMerge.Plan, onTake: (taken: List<EntryMerge.Entry>, declined: List<EntryMerge.Entry>) -> Unit, onDismiss: () -> Unit) {
    var dropped by remember(plan) { mutableStateOf(emptySet<Int>()) }
    var fromFile by remember(plan) { mutableStateOf(emptySet<Int>()) }
    var showUnwanted by remember(plan) { mutableStateOf(false) }
    var wantedAgain by remember(plan) { mutableStateOf(emptySet<Int>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.merge_title)) },
        text = {
            Column(Modifier.pcVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (plan.added.isNotEmpty()) {
                    Text(stringResource(Res.string.merge_added))
                    plan.added.forEachIndexed { index, entry ->
                        val taken = index !in dropped
                        ChoiceRow(
                            Modifier.toggleable(taken, role = Role.Checkbox) { dropped = if (it) dropped - index else dropped + index },
                            entryTitle(entry) + ": " + entryText(entry),
                        ) { Checkbox(checked = taken, onCheckedChange = null) }
                    }
                }
                if (plan.asked.isNotEmpty()) {
                    Text(stringResource(Res.string.merge_asked))
                    plan.asked.forEachIndexed { index, (mine, file) ->
                        val theirs = index in fromFile
                        Text(entryTitle(mine), style = MaterialTheme.typography.titleSmall)
                        Column(Modifier.selectableGroup()) {
                            ChoiceRow(
                                Modifier.selectable(!theirs, role = Role.RadioButton) { fromFile = fromFile - index },
                                stringResource(Res.string.merge_mine, entryText(mine)),
                            ) { RadioButton(selected = !theirs, onClick = null) }
                            ChoiceRow(
                                Modifier.selectable(theirs, role = Role.RadioButton) { fromFile = fromFile + index },
                                stringResource(Res.string.merge_file, entryText(file)),
                            ) { RadioButton(selected = theirs, onClick = null) }
                        }
                    }
                }
                if (plan.newer.isNotEmpty()) {
                    Text(stringResource(Res.string.merge_newer))
                    plan.newer.forEach { Text(entryTitle(it) + ": " + entryText(it), style = MaterialTheme.typography.bodyMedium) }
                }
                if (plan.unwanted.isNotEmpty()) {
                    Text(stringResource(Res.string.merge_unwanted, plan.unwanted.size))
                    if (!showUnwanted) {
                        TextButton(onClick = { showUnwanted = true }, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.merge_unwanted_show)) }
                    } else {
                        plan.unwanted.forEachIndexed { index, entry ->
                            val taken = index in wantedAgain
                            ChoiceRow(
                                Modifier.toggleable(taken, role = Role.Checkbox) { wantedAgain = if (it) wantedAgain + index else wantedAgain - index },
                                entryTitle(entry) + ": " + entryText(entry),
                            ) { Checkbox(checked = taken, onCheckedChange = null) }
                        }
                    }
                }
                if (plan.kept > 0) Text(stringResource(Res.string.merge_kept, plan.kept))
            }
        },
        confirmButton = {
            TextButton(onClick = { onTake(chosenEntries(plan, dropped, fromFile, wantedAgain), plan.added.filterIndexed { index, _ -> index in dropped }) }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.merge_take))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** [dropped] = places in [EntryMerge.Plan.added] not wanted, [fromFile] = places in `asked` where the file's one is, [wantedAgain] = places in `unwanted`. */
internal fun chosenEntries(plan: EntryMerge.Plan, dropped: Set<Int>, fromFile: Set<Int>, wantedAgain: Set<Int> = emptySet()): List<EntryMerge.Entry> =
    plan.unwanted.filterIndexed { index, _ -> index in wantedAgain } +
        plan.added.filterIndexed { index, _ -> index !in dropped } + plan.newer + plan.asked.filterIndexed { index, _ -> index in fromFile }.map { it.file }

@Composable
private fun ChoiceRow(modifier: Modifier, text: String, control: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        control()
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun entryTitle(entry: EntryMerge.Entry): String = stringResource(kindTitle(entry.fields[0]))

private fun kindTitle(kind: String): StringResource = when (kind) {
    "L" -> Res.string.merge_kind_l
    "A" -> Res.string.merge_kind_a
    "G" -> Res.string.merge_kind_g
    "AL" -> Res.string.merge_kind_al
    "T" -> Res.string.merge_kind_t
    "CM" -> Res.string.merge_kind_cm
    "MA" -> Res.string.merge_kind_ma
    "BG" -> Res.string.merge_kind_bg
    "W" -> Res.string.merge_kind_w
    "DD" -> Res.string.merge_kind_dd
    "QW" -> Res.string.merge_kind_qw
    "TP" -> Res.string.merge_kind_tp
    "BK" -> Res.string.merge_kind_bk
    "FL" -> Res.string.merge_kind_fl
    "DP" -> Res.string.merge_kind_dp
    "OA" -> Res.string.merge_kind_oa
    "GI" -> Res.string.merge_kind_gi
    "TO" -> Res.string.merge_kind_to
    "AK" -> Res.string.merge_kind_ak
    "FS" -> Res.string.merge_kind_fs
    "MP" -> Res.string.merge_kind_mp
    else -> Res.string.merge_kind_fi
}

/** What tells the entry from another: its own fields without the id, the balance the core adds and a profile's settings. */
@Composable
private fun entryText(entry: EntryMerge.Entry): String {
    // Not inside the join: a resource is read in composition only.
    val texts = ArrayList<String>()
    for (part in entryParts(entry)) texts += part.word?.let { stringResource(it) } ?: part.text
    return texts.joinToString(" · ")
}

/** One field: a [word] of the core's vocabulary in the app's language, else the [text] as it is shown. */
internal data class EntryPart(val text: String, val word: StringResource? = null)

internal fun entryParts(entry: EntryMerge.Entry): List<EntryPart> {
    val fields = entry.fields
    val shown = when (fields[0]) {
        "FI" -> 1 until fields.size
        "MP" -> 2..2
        "AL" -> 2..4
        else -> 2 until fields.drop(2).indexOf("bal").let { if (it < 0) fields.size else it + 2 }
    }
    return shown.filter { it < fields.size && fields[it].isNotBlank() && fields[it] != "-" }
        .map { EntryPart(fieldText(fields[it]), wordAt(fields[0], it, fields[it])) }
}

/** By place, not by text: a goal can be named "ASSETS". null = no word, or one this build does not know. */
private fun wordAt(kind: String, place: Int, field: String): StringResource? = when ("$kind$place") {
    "A3" -> AssetCategory.fromToken(field)?.let(::assetCategoryLabelRes)
    "G5" -> GoalMetric.fromToken(field)?.let(::goalMetricLabelRes)
    "AL3" -> AlertDirection.fromToken(field)?.let(::alertDirectionLabelRes)
    "T3" -> ManualTxLine.Type.fromToken(field)?.let(::typeLabelRes)
    "CM3", "BG2" -> categoryLabelRes(field)
    "W4" -> when (Instrument.kindOf(field)) {
        InstrumentKind.COIN -> Res.string.instrument_coin
        InstrumentKind.STOCK -> Res.string.instrument_security
        null -> null
    }
    "OA4" -> FlowLines.OwnUse.entries.firstOrNull { it.name == field }?.let(::useLabel)
    "AK3" -> TaxLines.AssetKind.entries.firstOrNull { it.name == field }?.let { kindLabel(it) }
    "FL4" -> if (field == "NONE") Res.string.merge_no_match else FlowLines.Kind.entries.firstOrNull { it.name == field }?.let { kindLabel(it) }
    "GI5" -> when (field) {
        "GIFT" -> Res.string.received_gift
        "INCOME" -> Res.string.received_payment
        else -> null
    }
    "TO3" -> if (field == "NEUFIRST") Res.string.tax_neu_first else null
    "TP2" -> when (field) {
        "PX" -> Res.string.merge_price
        "FX" -> Res.string.merge_rate
        else -> null
    }
    "FS3" -> when (field) {
        "REGION" -> Res.string.lookthrough_dim_region
        "COUNTRY" -> Res.string.lookthrough_dim_country
        "SECTOR" -> Res.string.lookthrough_dim_sector
        else -> null
    }
    else -> null
}

/** Days and amounts as the app writes them everywhere; a year stays one, and so does a code. */
private fun fieldText(field: String): String {
    runCatching { LocalDate.parse(field.take(10)) }.getOrNull()?.takeIf { field.length == 10 || field.getOrNull(10) in listOf('T', ' ') }
        ?.let { return DateFormats.day(it) }
    val number = field.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return field
    if (Regex("(19|20)[0-9]{2}").matches(field)) return field
    return Privacy.mask(Fmt.number(number, 0, 8, grouping = true, localeTag = null))
}
