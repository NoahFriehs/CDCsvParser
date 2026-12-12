package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.MappingGuess
import at.msd.friehs_bicha.cdcsvparser.app.MappingPreview
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.app.MappingSuggest
import at.msd.friehs_bicha.cdcsvparser.app.MappingTarget
import at.msd.friehs_bicha.cdcsvparser.app.RowKind
import at.msd.friehs_bicha.cdcsvparser.app.SignMode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
                    title = { Text(stringResource(R.string.mapping_title)) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.assets_cancel))
                        }
                    },
                    actions = {
                        if (editOnly) {
                            TextButton(
                                onClick = { onImport(profile) },
                                enabled = "date" in profile.columns && profile.name.isNotBlank(),
                            ) { Text(stringResource(R.string.assets_save)) }
                        } else {
                            TextButton(
                                onClick = { onImport(profile.copy(signature = preview?.header.orEmpty())) },
                                enabled = (preview?.total ?: 0) > 0,
                            ) { Text(stringResource(R.string.mapping_import)) }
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
                    stringResource(if (editOnly) R.string.mapping_edit_intro else R.string.mapping_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!profile.verified) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.mapping_unverified),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (!editOnly) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                        if (actions.suggest != null) {
                            OutlinedButton(onClick = { consent = true }, enabled = !suggesting) {
                                Text(stringResource(if (suggesting) R.string.mapping_suggest_running else R.string.mapping_suggest))
                            }
                        }
                        TextButton(onClick = onSupportedExport) { Text(stringResource(R.string.mapping_supported)) }
                    }
                    if (actions.templates.isNotEmpty()) {
                        Box {
                            TextButton(onClick = { templatesOpen = true }) { Text(stringResource(R.string.mapping_start_from)) }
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
                        stringResource(R.string.mapping_suggest_failed, it),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                TextField(
                    value = profile.name,
                    onValueChange = { profile = profile.copy(name = it.take(64)) },
                    label = { Text(stringResource(R.string.mapping_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Heading(R.string.mapping_section_target)
                Segmented(
                    options = MappingTarget.entries.map { it to targetLabel(it) },
                    selected = profile.target,
                    // A card file has no cash account: its payments would count twice.
                    onSelect = { profile = profile.copy(target = it, bookCash = profile.bookCash && it != MappingTarget.CARD) },
                )

                Heading(R.string.mapping_section_format)
                ChipRow(
                    label = R.string.mapping_delimiter,
                    options = listOf(';' to ";", ',' to ",", '\t' to stringResource(R.string.mapping_delimiter_tab), '|' to "|"),
                    selected = profile.delimiter,
                    onSelect = { profile = profile.copy(delimiter = it) },
                )
                ChipRow(
                    label = R.string.mapping_decimal,
                    options = listOf(null to stringResource(R.string.mapping_auto), ',' to ",", '.' to "."),
                    selected = profile.decimal,
                    onSelect = { profile = profile.copy(decimal = it) },
                )
                ChipRow(
                    label = R.string.mapping_charset,
                    options = charsets.map { it to it },
                    selected = charset,
                    onSelect = onCharset,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.mapping_header_row, profile.headerRows + 1),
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
                    label = { Text(stringResource(R.string.mapping_date_format)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Heading(R.string.mapping_section_columns)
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

                Heading(R.string.mapping_section_amounts)
                Segmented(
                    options = SignMode.entries.map { it to signLabel(it) },
                    selected = profile.sign,
                    onSelect = { profile = profile.copy(sign = it) },
                )
                SwitchRow(
                    label = stringResource(R.string.mapping_domestic),
                    checked = profile.domestic,
                    enabled = true,
                    onCheckedChange = { profile = profile.copy(domestic = it) },
                )
                if (profile.target != MappingTarget.CARD) {
                    SwitchRow(
                        label = stringResource(R.string.mapping_book_cash),
                        checked = profile.bookCash,
                        enabled = true,
                        onCheckedChange = { profile = profile.copy(bookCash = it) },
                    )
                }
                TextField(
                    value = profile.currency,
                    onValueChange = { profile = profile.copy(currency = it.uppercase().take(10)) },
                    label = { Text(stringResource(R.string.mapping_currency)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Heading(R.string.mapping_section_kinds)
                Picker(
                    label = stringResource(R.string.mapping_kind_default),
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
                    Heading(R.string.mapping_section_preview)
                    PreviewBlock(preview)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun PreviewBlock(preview: MappingPreview?) {
    if (preview == null || preview.total == 0) {
        Text(
            stringResource(R.string.mapping_preview_none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (preview == null) return
    Text(
        stringResource(R.string.mapping_preview_summary, preview.total, preview.failed, preview.ignored, preview.assets),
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
            stringResource(R.string.mapping_error_line, error.line, stringResource(reasonLabel(error.reason))),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun SuggestConsent(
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
        title = { Text(stringResource(R.string.mapping_suggest_title, host)) },
        text = {
            Column {
                Text(
                    pluralStringResource(
                        R.plurals.mapping_suggest_text,
                        MappingSuggest.SAMPLE_ROWS,
                        MappingSuggest.SAMPLE_ROWS,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                SwitchRow(
                    label = stringResource(R.string.mapping_suggest_real),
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
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSend(text) }) { Text(stringResource(R.string.mapping_suggest_send)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.assets_cancel)) } },
    )
}

@Composable
private fun Heading(@StringRes text: Int) {
    Spacer(Modifier.height(16.dp))
    Text(stringResource(text), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun <T> Segmented(options: List<Pair<T, Int>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(label), maxLines = 1) }
        }
    }
}

@Composable
private fun <T> ChipRow(@StringRes label: Int, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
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
private fun <T> Picker(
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

private fun number(v: Double): String = java.text.DecimalFormat("#,##0.########").format(v)

@StringRes
private fun targetLabel(target: MappingTarget): Int = when (target) {
    MappingTarget.CRYPTO -> R.string.mapping_target_crypto
    MappingTarget.SECURITIES -> R.string.mapping_target_securities
    MappingTarget.CARD -> R.string.mapping_target_card
    MappingTarget.CASH -> R.string.mapping_target_cash
}

@StringRes
private fun signLabel(sign: SignMode): Int = when (sign) {
    SignMode.AS_IS -> R.string.mapping_sign_asis
    SignMode.NEGATE -> R.string.mapping_sign_negate
    SignMode.BY_KIND -> R.string.mapping_sign_bykind
}

@StringRes
internal fun kindLabel(kind: RowKind): Int = when (kind) {
    RowKind.BUY -> R.string.mapping_kind_buy
    RowKind.SELL -> R.string.mapping_kind_sell
    RowKind.DEPOSIT -> R.string.mapping_kind_deposit
    RowKind.WITHDRAWAL -> R.string.mapping_kind_withdrawal
    RowKind.DIVIDEND -> R.string.mapping_kind_dividend
    RowKind.INTEREST -> R.string.mapping_kind_interest
    RowKind.FEE -> R.string.mapping_kind_fee
    RowKind.TAX -> R.string.mapping_kind_tax
    RowKind.CARD -> R.string.mapping_kind_card
    RowKind.REWARD -> R.string.mapping_kind_reward
    RowKind.TRANSFER_IN -> R.string.mapping_kind_transfer_in
    RowKind.TRANSFER_OUT -> R.string.mapping_kind_transfer_out
    RowKind.IGNORE -> R.string.mapping_kind_ignore
}

@StringRes
private fun fieldLabel(field: String): Int = when (field) {
    "date" -> R.string.mapping_field_date
    "amount" -> R.string.mapping_field_amount
    "kind" -> R.string.mapping_field_kind
    "asset" -> R.string.mapping_field_asset
    "isin" -> R.string.mapping_field_isin
    "name" -> R.string.mapping_field_name
    "quantity" -> R.string.mapping_field_quantity
    "price" -> R.string.mapping_field_price
    "fee" -> R.string.mapping_field_fee
    "tax" -> R.string.mapping_field_tax
    "currency" -> R.string.mapping_field_currency
    "description" -> R.string.mapping_field_description
    else -> R.string.mapping_field_id
}

@StringRes
private fun reasonLabel(reason: String): Int = when (reason) {
    "date" -> R.string.mapping_reason_date
    "amount" -> R.string.mapping_reason_amount
    "quantity" -> R.string.mapping_reason_quantity
    else -> R.string.mapping_reason_columns
}
