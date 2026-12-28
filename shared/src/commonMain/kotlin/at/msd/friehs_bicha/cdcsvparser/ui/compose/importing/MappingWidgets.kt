package at.msd.friehs_bicha.cdcsvparser.ui.compose.importing

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.MappingPreview
import at.msd.friehs_bicha.cdcsvparser.app.MappingSuggest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_error_line
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_preview_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_preview_summary
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_profile_incomplete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_suggest_real
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_suggest_send
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_suggest_text
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_suggest_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.SwitchRow
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PreviewBlock(
    preview: MappingPreview?,
    /** The name or the currency is missing: the core refuses such a profile whatever is mapped. */
    incomplete: Boolean = false,
) {
    if (preview == null || preview.total == 0) {
        Text(
            stringResource(if (preview == null && incomplete) Res.string.mapping_profile_incomplete else Res.string.mapping_preview_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (preview == null) return
    Text(
        stringResource(Res.string.mapping_preview_summary, preview.total, preview.failed, preview.ignored, preview.assets),
        style = MaterialTheme.typography.bodyMedium,
    )
    if (preview.firstDate.isNotEmpty()) {
        Text(
            "${preview.firstDate} – ${preview.lastDate}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(8.dp))
    preview.rows.forEach { row ->
        val legs = buildList {
            add(stringResource(kindLabel(row.kind)))
            if (row.asset.isNotEmpty()) add(if (row.quantity != 0.0) "${row.asset} ${number(row.quantity)}" else row.asset)
            if (row.cash != 0.0) add("${number(row.cash)} ${row.currency}")
            if (row.fee != 0.0) add("− ${number(row.fee)}")
            if (row.tax != 0.0) add("− ${number(row.tax)}")
        }
        Column(Modifier.padding(vertical = 3.dp)) {
            Text(
                "${row.date.take(10)} · ${legs.joinToString(" · ")}",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (row.description.isNotEmpty()) {
                Text(
                    row.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
    preview.errors.forEach { error ->
        Text(
            stringResource(Res.string.mapping_error_line, error.line, stringResource(reasonLabel(error.reason))),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
internal fun SuggestConsent(
    lines: List<String>,
    headerRows: Int,
    host: String,
    onDismiss: () -> Unit,
    onSend: (String) -> Unit,
) {
    var real by remember { mutableStateOf(false) }
    // One scramble per switch position: the text shown is the text sent.
    val text = remember(real, lines, headerRows) {
        MappingSuggest.userPrompt(lines, headerRows, scrambled = !real)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.mapping_suggest_title, host)) },
        text = {
            Column {
                Text(
                    pluralStringResource(
                        Res.plurals.mapping_suggest_text,
                        MappingSuggest.SAMPLE_ROWS,
                        MappingSuggest.SAMPLE_ROWS,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                SwitchRow(
                    label = stringResource(Res.string.mapping_suggest_real),
                    checked = real,
                    enabled = true,
                    onCheckedChange = { real = it },
                )
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .heightIn(max = 220.dp)
                        .pcVerticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSend(text) }) { Text(stringResource(Res.string.mapping_suggest_send)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
internal fun Heading(text: StringResource) {
    Spacer(Modifier.height(16.dp))
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(6.dp))
}

/** One choice of a few; the chips wrap, so no label is cut to where two read the same. */
@Composable
internal fun <T> ChoiceChips(options: List<Pair<T, StringResource>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth().selectableGroup()) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(stringResource(label)) },
                modifier = Modifier.a11yTarget(),
            )
        }
    }
}

@Composable
internal fun <T> ChipRow(label: StringResource, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(120.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            options.forEach { (value, text) ->
                FilterChip(selected = value == selected, onClick = { onSelect(value) }, label = { Text(text) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun <T> Picker(
    label: String,
    options: List<T>,
    selected: T,
    text: @Composable (T) -> String,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
        modifier = Modifier.padding(vertical = 3.dp),
    ) {
        TextField(
            value = text(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, maxLines = 1) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(text(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    },
                )
            }
        }
    }
}
