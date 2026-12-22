package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import at.msd.friehs_bicha.cdcsvparser.app.MappingGuess
import at.msd.friehs_bicha.cdcsvparser.app.MappingPreview
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.app.MappingSuggest
import at.msd.friehs_bicha.cdcsvparser.app.MappingTarget
import at.msd.friehs_bicha.cdcsvparser.app.RowKind
import at.msd.friehs_bicha.cdcsvparser.app.SignMode
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_auto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_book_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_charset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_currency
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_date_format
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_decimal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_delimiter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_delimiter_tab
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_domestic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_edit_intro
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_header_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_import
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_intro
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_default
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_section_amounts
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_section_columns
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_section_format
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_section_kinds
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_section_preview
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_section_target
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_start_from
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_suggest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_suggest_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_suggest_running
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_supported
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_unverified
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The mapping editor's hooks into the core and the model (the host runs them off the main thread). */
class MappingActions(
    /** The file read through a profile; null = the core rejected it. */
    val preview: suspend (MappingProfile) -> MappingPreview?,
    /** The suggestion for the prompt text, or the failure reason. Null when no model is configured. */
    val suggest: (suspend (system: String, user: String) -> Result<String>)?,
    /** The host the suggestion goes to (the consent sheet names it). */
    val suggestHost: String?,
    /** Profiles the "Start from" menu copies the settings of (built-ins first). */
    val templates: List<MappingProfile> = emptyList(),
)

/**
 * The column mapping of a CSV the app has no parser for: the file format,
 * which column holds which field, the kind words, and the core's preview
 * of the booked rows. [lines] = the file as decoded with the encoding the
 * user picked ([charsets], [charset]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MappingDialog(
    lines: List<String>,
    initial: MappingProfile,
    charsets: List<String>,
    charset: String,
    onCharset: (String) -> Unit,
    actions: MappingActions,
    onImport: (MappingProfile) -> Unit,
    onSupportedExport: () -> Unit,
    onDismiss: () -> Unit,
    /** A saved profile without its file: Save instead of Import, no preview, no suggestion. */
    editOnly: Boolean = false,
) {
    var profile by remember { mutableStateOf(initial) }
    var templatesOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<MappingPreview?>(null) }
    var consent by remember { mutableStateOf(false) }
    var suggesting by remember { mutableStateOf(false) }
    var suggestError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(profile, lines) {
        if (editOnly) return@LaunchedEffect
        delay(250)
        preview = actions.preview(profile)
    }
    val cells = remember(lines, profile.delimiter, profile.headerRows) { MappingGuess.headerCells(lines, profile) }
    val fileWords = remember(lines, profile.delimiter, profile.headerRows, profile.columns["kind"]) {
        MappingGuess.kindWords(lines, profile)
    }
    // The words the profile already maps stay editable without the file.
    val words = (fileWords + profile.kinds.map { it.first }).distinct()

    if (consent) {
        SuggestConsent(
            lines = lines,
            headerRows = profile.headerRows,
            host = actions.suggestHost.orEmpty(),
            onDismiss = { consent = false },
            onSend = { user ->
                consent = false
                val suggest = actions.suggest ?: return@SuggestConsent
                suggesting = true
                suggestError = null
                scope.launch {
                    suggest(MappingSuggest.SYSTEM, user)
                        .onSuccess { text ->
                            val next = MappingSuggest
                                .parseReply(text, profile, MappingGuess.headerCells(lines, profile))
                            if (next == null) suggestError = text.take(120) else profile = next
                        }
                        .onFailure { suggestError = it.message ?: it.javaClass.simpleName }
                    suggesting = false
                }
            },
        )
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(Res.string.mapping_title)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.cancel))
                        }
                    },
                    actions = {
                        if (editOnly) {
                            TextButton(
                                onClick = { onImport(profile) },
                                enabled = "date" in profile.columns && profile.name.isNotBlank(),
                            ) { Text(stringResource(Res.string.assets_save)) }
                        } else {
                            TextButton(
                                onClick = { onImport(profile.copy(signature = preview?.header.orEmpty())) },
                                enabled = (preview?.total ?: 0) > 0,
                            ) { Text(stringResource(Res.string.mapping_import)) }
                        }
                    },
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    stringResource(if (editOnly) Res.string.mapping_edit_intro else Res.string.mapping_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!profile.verified) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(Res.string.mapping_unverified),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (!editOnly) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        if (actions.suggest != null) {
                            OutlinedButton(onClick = { consent = true }, enabled = !suggesting) {
                                Text(stringResource(if (suggesting) Res.string.mapping_suggest_running else Res.string.mapping_suggest))
                            }
                        }
                        TextButton(onClick = onSupportedExport) { Text(stringResource(Res.string.mapping_supported)) }
                    }
                    if (actions.templates.isNotEmpty()) {
                        Box {
                            TextButton(onClick = { templatesOpen = true }) { Text(stringResource(Res.string.mapping_start_from)) }
                            DropdownMenu(expanded = templatesOpen, onDismissRequest = { templatesOpen = false }) {
                                actions.templates.forEach { template ->
                                    DropdownMenuItem(
                                        text = { Text(template.name) },
                                        onClick = {
                                            templatesOpen = false
                                            profile = MappingGuess.startFrom(profile, template)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
                suggestError?.let {
                    Text(
                        stringResource(Res.string.mapping_suggest_failed, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextField(
                    value = profile.name,
                    onValueChange = { profile = profile.copy(name = it.take(64)) },
                    label = { Text(stringResource(Res.string.mapping_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Heading(Res.string.mapping_section_target)
                Segmented(
                    options = MappingTarget.entries.map { it to targetLabel(it) },
                    selected = profile.target,
                    // A card file has no cash account: its payments would count twice.
                    onSelect = { profile = profile.copy(target = it, bookCash = profile.bookCash && it != MappingTarget.CARD) },
                )

                Heading(Res.string.mapping_section_format)
                ChipRow(
                    label = Res.string.mapping_delimiter,
                    options = listOf(';' to ";", ',' to ",", '\t' to stringResource(Res.string.mapping_delimiter_tab), '|' to "|"),
                    selected = profile.delimiter,
                    onSelect = { profile = profile.copy(delimiter = it) },
                )
                ChipRow(
                    label = Res.string.mapping_decimal,
                    options = listOf(null to stringResource(Res.string.mapping_auto), ',' to ",", '.' to "."),
                    selected = profile.decimal,
                    onSelect = { profile = profile.copy(decimal = it) },
                )
                ChipRow(
                    label = Res.string.mapping_charset,
                    options = charsets.map { it to it },
                    selected = charset,
                    onSelect = onCharset,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(Res.string.mapping_header_row, profile.headerRows + 1),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { profile = profile.copy(headerRows = profile.headerRows - 1) },
                        enabled = profile.headerRows > 0,
                    ) { Text("−") }
                    TextButton(
                        onClick = { profile = profile.copy(headerRows = profile.headerRows + 1) },
                        enabled = profile.headerRows < minOf(20, lines.size - 1),
                    ) { Text("+") }
                }
                TextField(
                    value = profile.dateFormat,
                    onValueChange = { profile = profile.copy(dateFormat = it.trim().ifEmpty { "auto" }) },
                    label = { Text(stringResource(Res.string.mapping_date_format)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Heading(Res.string.mapping_section_columns)
                MappingProfile.FIELDS.forEach { field ->
                    Picker(
                        label = stringResource(fieldLabel(field)),
                        options = listOf<String?>(null) + cells,
                        selected = profile.columns[field],
                        text = { it ?: "–" },
                        onSelect = { cell ->
                            profile = profile.copy(
                                columns = if (cell == null) profile.columns - field else profile.columns + (field to cell),
                            )
                        },
                    )
                }

                Heading(Res.string.mapping_section_amounts)
                Segmented(
                    options = SignMode.entries.map { it to signLabel(it) },
                    selected = profile.sign,
                    onSelect = { profile = profile.copy(sign = it) },
                )
                SwitchRow(
                    label = stringResource(Res.string.mapping_domestic),
                    checked = profile.domestic,
                    enabled = true,
                    onCheckedChange = { profile = profile.copy(domestic = it) },
                )
                if (profile.target != MappingTarget.CARD) {
                    SwitchRow(
                        label = stringResource(Res.string.mapping_book_cash),
                        checked = profile.bookCash,
                        enabled = true,
                        onCheckedChange = { profile = profile.copy(bookCash = it) },
                    )
                }
                TextField(
                    value = profile.currency,
                    onValueChange = { profile = profile.copy(currency = it.uppercase().take(10)) },
                    label = { Text(stringResource(Res.string.mapping_currency)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Heading(Res.string.mapping_section_kinds)
                Picker(
                    label = stringResource(Res.string.mapping_kind_default),
                    options = RowKind.entries.toList(),
                    selected = profile.defaultKind,
                    text = { stringResource(kindLabel(it)) },
                    onSelect = { profile = profile.copy(defaultKind = it) },
                )
                words.forEach { word ->
                    val current = profile.kinds.firstOrNull { it.first == word }?.second ?: profile.defaultKind
                    Picker(
                        label = word,
                        options = RowKind.entries.toList(),
                        selected = current,
                        text = { stringResource(kindLabel(it)) },
                        onSelect = { kind ->
                            profile = profile.copy(kinds = profile.kinds.filterNot { it.first == word } + (word to kind))
                        },
                    )
                }

                if (!editOnly) {
                    Heading(Res.string.mapping_section_preview)
                    PreviewBlock(preview)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
