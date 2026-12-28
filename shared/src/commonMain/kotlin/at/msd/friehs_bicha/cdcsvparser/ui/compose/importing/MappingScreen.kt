package at.msd.friehs_bicha.cdcsvparser.ui.compose.importing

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_currency_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_date_format
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_date_format_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_decimal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_delimiter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_delimiter_tab
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_domestic
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_edit_intro
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_header_down
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_header_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_header_up
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_import
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_intro
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_kind_default
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_leave_confirm
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_leave_stay
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_leave_text
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_leave_title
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
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.SwitchRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

/** An edited profile as saved state. The name travels on its own: a profile line without one does not read back. */
internal fun draftOf(profile: MappingProfile): List<String> = listOf(profile.copy(name = "-").toLine(), profile.name)

/** The draft put back; [initial] when it is another profile's or does not read (a null here would crash the editor). */
internal fun draftBack(draft: List<String>, initial: MappingProfile): MappingProfile =
    MappingProfile.fromLine(draft[0], draft = true)?.takeIf { it.id == initial.id }?.copy(name = draft[1]) ?: initial

private fun profileSaver(initial: MappingProfile) = listSaver<MappingProfile, String>(
    save = { draftOf(it) },
    restore = { draftBack(it, initial) },
)

/** Leaving asks first once the user changed something: the choices and the picked file go with the editor. */
internal fun leaveAsks(profile: MappingProfile, initial: MappingProfile): Boolean = profile != initial

/** A preview with the settings (without the name) and the lines it was read from. */
private class ReadPreview(val profile: MappingProfile, val lines: List<String>, val preview: MappingPreview?)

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
    /** Why the last Save did not land; the edits stay. */
    saveError: String? = null,
) {
    // The edits outlive a rotation; another profile's leftovers are not taken for this one's.
    var profile by rememberSaveable(stateSaver = profileSaver(initial)) { mutableStateOf(initial) }
    var templatesOpen by remember { mutableStateOf(false) }
    var read by remember { mutableStateOf<ReadPreview?>(null) }
    // A preview of other settings or another encoding is none: Import books what it shows.
    val preview = read?.takeIf { it.lines === lines && it.profile == profile.copy(name = "") }?.preview
    var consent by remember { mutableStateOf(false) }
    var suggesting by remember { mutableStateOf(false) }
    var suggestError by remember { mutableStateOf<String?>(null) }
    // What the user tapped to leave, held until they confirm that the choices may go.
    var leaving by remember { mutableStateOf<(() -> Unit)?>(null) }
    val leave: (() -> Unit) -> Unit = { how -> if (leaveAsks(profile, initial)) leaving = how else how() }
    val scope = rememberCoroutineScope()
    // The name changes no row: typing it does not read the file again.
    LaunchedEffect(profile.copy(name = ""), lines) {
        if (editOnly) return@LaunchedEffect
        delay(250)
        val asked = profile
        read = ReadPreview(asked.copy(name = ""), lines, actions.preview(asked))
    }
    val cells = remember(lines, profile.delimiter, profile.headerRows) { MappingGuess.headerCells(lines, profile) }
    // Off the main thread: it splits every line of the file.
    val fileWords by produceState(emptyList<String>(), lines, profile.delimiter, profile.headerRows, profile.columns["kind"]) {
        val asked = profile
        value = withContext(Dispatchers.Default) { MappingGuess.kindWords(lines, asked) }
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
                                .parseReply(text, profile, lines)
                            if (next == null) suggestError = text.take(120) else profile = next
                        }
                        .onFailure { suggestError = it.message ?: it::class.simpleName }
                    suggesting = false
                }
            },
        )
    }

    Dialog(onDismissRequest = { leave(onDismiss) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        leaving?.let { how ->
            ConfirmDialog(
                title = stringResource(Res.string.mapping_leave_title),
                text = stringResource(Res.string.mapping_leave_text),
                confirmLabel = stringResource(Res.string.mapping_leave_confirm),
                onConfirm = {
                    leaving = null
                    how()
                },
                onDismiss = { leaving = null },
                dismissLabel = stringResource(Res.string.mapping_leave_stay),
                destructive = true,
            )
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(Res.string.mapping_title)) },
                    navigationIcon = {
                        HintIconButton(stringResource(Res.string.cancel), onClick = { leave(onDismiss) }) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(Res.string.cancel))
                        }
                    },
                    actions = {
                        if (editOnly) {
                            TextButton(
                                onClick = { onImport(profile) },
                                enabled = profile.savable,
                            ) { Text(stringResource(Res.string.assets_save)) }
                        } else {
                            TextButton(
                                onClick = { onImport(profile.copy(signature = preview?.header.orEmpty())) },
                                enabled = (preview?.total ?: 0) > 0 && profile.savable,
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
                    .pcVerticalScroll(rememberScrollState())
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
                        TextButton(onClick = { leave(onSupportedExport) }) { Text(stringResource(Res.string.mapping_supported)) }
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
                saveError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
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
                    onValueChange = { profile = profile.copy(name = MappingProfile.clippedName(it)) },
                    label = { Text(stringResource(Res.string.mapping_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Heading(Res.string.mapping_section_target)
                ChoiceChips(
                    options = MappingTarget.entries.map { it to targetLabel(it) },
                    selected = profile.target,
                    onSelect = { profile = profile.withTarget(it) },
                )

                val edit: ((MappingProfile) -> MappingProfile) -> Unit = { change -> profile = change(profile) }
                FormatSection(profile, edit, lines, editOnly, charsets, charset, onCharset, lastHeaderRow = lines.size - 1)
                ColumnsSection(profile, edit, cells)
                AmountsSection(profile, edit)
                KindsSection(profile, edit, words)

                if (!editOnly) {
                    Heading(Res.string.mapping_section_preview)
                    PreviewBlock(preview, incomplete = profile.name.isBlank() || profile.currency.isBlank())
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** The file format: separator, decimal sign, encoding, header line, date format. [edit] changes the latest profile. */
@Composable
private fun FormatSection(
    profile: MappingProfile,
    edit: ((MappingProfile) -> MappingProfile) -> Unit,
    lines: List<String>,
    editOnly: Boolean,
    charsets: List<String>,
    charset: String,
    onCharset: (String) -> Unit,
    lastHeaderRow: Int,
) {
    var dateFormatText by remember { mutableStateOf(profile.dateFormat) }
    Heading(Res.string.mapping_section_format)
    // The saved header line is all there is without the file: another separator or
    // line would only stop the profile from matching its files.
    if (!editOnly) {
        ChipRow(
            label = Res.string.mapping_delimiter,
            options = listOf(';' to ";", ',' to ",", '\t' to stringResource(Res.string.mapping_delimiter_tab), '|' to "|"),
            selected = profile.delimiter,
            onSelect = { edit { p -> MappingGuess.reread(lines, p, delimiter = it) } },
        )
    }
    ChipRow(
        label = Res.string.mapping_decimal,
        options = listOf(null to stringResource(Res.string.mapping_auto), ',' to ",", '.' to "."),
        selected = profile.decimal,
        onSelect = { edit { p -> p.copy(decimal = it) } },
    )
    if (!editOnly) {
        ChipRow(
            label = Res.string.mapping_charset,
            options = charsets.map { it to it },
            selected = charset,
            onSelect = onCharset,
        )
        val headerUp = stringResource(Res.string.mapping_header_up)
        val headerDown = stringResource(Res.string.mapping_header_down)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.mapping_header_row, profile.headerRows + 1),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
            )
            TextButton(
                onClick = { edit { p -> MappingGuess.reread(lines, p, headerRows = p.headerRows - 1) } },
                enabled = profile.headerRows > 0,
                modifier = Modifier.semantics { contentDescription = headerUp },
            ) { Text("−") }
            TextButton(
                onClick = { edit { p -> MappingGuess.reread(lines, p, headerRows = p.headerRows + 1) } },
                enabled = profile.headerRows < minOf(20, lastHeaderRow),
                modifier = Modifier.semantics { contentDescription = headerDown },
            ) { Text("+") }
        }
    }
    TextField(
        // As typed: a space before the time, and an emptied field while the user types on.
        value = dateFormatText.takeIf { it.trim().ifEmpty { "auto" } == profile.dateFormat } ?: profile.dateFormat,
        onValueChange = {
            dateFormatText = it
            edit { p -> p.copy(dateFormat = it.trim().ifEmpty { "auto" }) }
        },
        label = { Text(stringResource(Res.string.mapping_date_format)) },
        isError = !profile.dateFormatOk,
        supportingText = if (profile.dateFormatOk) null else {
            { Text(stringResource(Res.string.mapping_date_format_invalid)) }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Which column holds which field. */
@Composable
private fun ColumnsSection(
    profile: MappingProfile,
    edit: ((MappingProfile) -> MappingProfile) -> Unit,
    cells: List<String>,
) {
    Heading(Res.string.mapping_section_columns)
    MappingProfile.FIELDS.forEach { field ->
        Picker(
            label = stringResource(fieldLabel(field)),
            options = listOf<String?>(null) + cells,
            selected = profile.columns[field],
            text = { it ?: "–" },
            onSelect = { cell ->
                edit { p -> p.copy(columns = if (cell == null) p.columns - field else p.columns + (field to cell)) }
            },
        )
    }
}

/** The amounts' sign, what is booked beside them and their currency. */
@Composable
private fun AmountsSection(profile: MappingProfile, edit: ((MappingProfile) -> MappingProfile) -> Unit) {
    Heading(Res.string.mapping_section_amounts)
    ChoiceChips(
        options = SignMode.entries.map { it to signLabel(it) },
        selected = profile.sign,
        onSelect = { edit { p -> p.copy(sign = it) } },
    )
    SwitchRow(
        label = stringResource(Res.string.mapping_domestic),
        checked = profile.domestic,
        enabled = true,
        onCheckedChange = { edit { p -> p.copy(domestic = it) } },
    )
    if (profile.target != MappingTarget.CARD) {
        SwitchRow(
            label = stringResource(Res.string.mapping_book_cash),
            checked = profile.bookCash,
            enabled = true,
            onCheckedChange = { edit { p -> p.copy(bookCash = it) } },
        )
    }
    TextField(
        value = profile.currency,
        onValueChange = { edit { p -> p.copy(currency = it.uppercase().take(10)) } },
        label = { Text(stringResource(Res.string.mapping_currency)) },
        isError = !profile.currencyOk,
        supportingText = if (profile.currencyOk) null else {
            { Text(stringResource(Res.string.mapping_currency_missing)) }
        },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** What each kind word of the file stands for. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KindsSection(
    profile: MappingProfile,
    edit: ((MappingProfile) -> MappingProfile) -> Unit,
    words: List<String>,
) {
    Heading(Res.string.mapping_section_kinds)
    Picker(
        label = stringResource(Res.string.mapping_kind_default),
        options = RowKind.entries.toList(),
        selected = profile.defaultKind,
        text = { stringResource(kindLabel(it)) },
        onSelect = { edit { p -> p.copy(defaultKind = it) } },
    )
    words.forEach { word ->
        val current = MappingGuess.shownKind(profile, word)
        Picker(
            label = word,
            options = RowKind.entries.toList(),
            selected = current,
            text = { stringResource(kindLabel(it)) },
            onSelect = { kind -> edit { p -> MappingGuess.withKind(p, word, kind) } },
        )
    }
}
