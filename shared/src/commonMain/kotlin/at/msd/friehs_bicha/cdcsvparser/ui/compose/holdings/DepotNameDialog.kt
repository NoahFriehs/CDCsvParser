package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.DepotNames
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_join_with
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_joined
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_name_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_original
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_rename
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_rejected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSheetSection
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * Renames the depot that shows as [shown], or joins it with one of [others]
 * (label to the name it shows under). The original names come back with one tap.
 */
@Composable
internal fun DepotNameDialog(shown: String, others: Map<String, String>, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val section = rememberSheetSection(DepotNames.KIND, DepotNames::parse, { it.id }, onChanged = {})
    val names by produceState<Map<String, String>?>(null, shown) {
        value = DepotNames.shownNames(coreAnswer { CoreService.query("DEPOTNAMES") })
    }
    val members = names?.let { DepotNames.members(shown, it) } ?: return
    val given = section.rows.filter { it.depot in members }
    val labels = members.map { key -> sourceText(key) { stringResource(it) } }
    DepotNameContent(
        label = sourceText(shown) { stringResource(it) },
        members = labels,
        others = others.keys.toList(),
        renamed = given.isNotEmpty(),
        rejected = section.coreRejected,
        onEdited = { section.coreRejected = false },
        onDismiss = onDismiss,
        onSave = { typed ->
            val lines = DepotNames.linesFor(members, typed, others)
            val itself = DepotNames.backToItself(members, typed, others)
            scope.launch {
                // First: with its rename still there the others would follow it to the old name.
                val back = given.filter { it.depot == itself }.all { section.delete(it) == true }
                if (back && (lines.isEmpty() || section.upsertAll(lines) == true)) onDismiss()
            }
        },
        onOriginal = {
            scope.launch {
                // Still open = still renamed.
                if (given.all { section.delete(it) == true }) onDismiss()
            }
        },
    )
}

@Composable
private fun DepotNameContent(
    label: String,
    members: List<String>,
    others: List<String>,
    renamed: Boolean,
    rejected: Boolean,
    onEdited: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onOriginal: () -> Unit,
) {
    var text by remember { mutableStateOf(label) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.depot_rename)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                OutlinedTextField(value = text, onValueChange = {
                    text = it
                    onEdited()
                }, label = { Text(stringResource(Res.string.depot_name)) }, singleLine = true)
                if (renamed) {
                    Text(stringResource(Res.string.depot_joined, members.joinToString(", ")), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = onOriginal) { Text(stringResource(Res.string.depot_original)) }
                }
                if (others.isNotEmpty()) {
                    Text(stringResource(Res.string.depot_join_with), style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { other ->
                            FilterChip(selected = text.equals(other, ignoreCase = true), onClick = { text = other }, label = { Text(other) })
                        }
                    }
                }
                Text(stringResource(Res.string.depot_name_hint), style = MaterialTheme.typography.bodySmall)
                if (rejected) Text(stringResource(Res.string.flows_rejected), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onSave(text) }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
