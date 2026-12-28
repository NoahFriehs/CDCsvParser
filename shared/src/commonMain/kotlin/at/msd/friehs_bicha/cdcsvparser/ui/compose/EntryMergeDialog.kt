package at.msd.friehs_bicha.cdcsvparser.ui.compose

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
import at.msd.friehs_bicha.cdcsvparser.core.EntryMerge
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_take
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_title
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Which entries of a copy to take: new ones are ticked, of two different ones the one here is chosen. */
@Composable
internal fun EntryMergeDialog(plan: EntryMerge.Plan, onTake: (List<EntryMerge.Entry>) -> Unit, onDismiss: () -> Unit) {
    var dropped by remember(plan) { mutableStateOf(emptySet<Int>()) }
    var fromFile by remember(plan) { mutableStateOf(emptySet<Int>()) }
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
                if (plan.kept > 0) Text(stringResource(Res.string.merge_kept, plan.kept))
            }
        },
        confirmButton = {
            TextButton(onClick = { onTake(chosenEntries(plan, dropped, fromFile)) }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.merge_take))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** [dropped] = places in [EntryMerge.Plan.added] not wanted, [fromFile] = places in `asked` where the file's one is. */
internal fun chosenEntries(plan: EntryMerge.Plan, dropped: Set<Int>, fromFile: Set<Int>): List<EntryMerge.Entry> =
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
internal fun entryText(entry: EntryMerge.Entry): String {
    val fields = entry.fields
    val shown = when (fields[0]) {
        "FI" -> fields.drop(1)
        "MP" -> fields.drop(2).take(1)
        "AL" -> fields.drop(2).take(3)
        else -> fields.drop(2).takeWhile { it != "bal" }
    }
    return shown.filter { it.isNotBlank() && it != "-" }
        .joinToString(" · ", transform = ::fieldText)
}

/** Days and amounts as the app writes them everywhere; a year stays one, and so does a code. */
private fun fieldText(field: String): String {
    runCatching { LocalDate.parse(field.take(10)) }.getOrNull()?.takeIf { field.length == 10 || field.getOrNull(10) in listOf('T', ' ') }
        ?.let { return DateFormats.day(it) }
    val number = field.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return field
    if (Regex("(19|20)[0-9]{2}").matches(field)) return field
    return Privacy.mask(Fmt.number(number, 0, 8, grouping = true, localeTag = null))
}
