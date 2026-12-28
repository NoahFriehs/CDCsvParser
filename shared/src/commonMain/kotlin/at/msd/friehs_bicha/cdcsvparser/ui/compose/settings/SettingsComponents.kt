package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecureTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.clear_key
import at.msd.friehs_bicha.cdcsvparser.shared.resources.hide_key
import at.msd.friehs_bicha.cdcsvparser.shared.resources.key_not_stored
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_clear
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_copy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_hide
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_show
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_verbose_core
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_verbose_core_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.show_key
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SecureWhileShown
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * The log viewer. File + severity are chosen with compact
 * segmented rows; the body is a self-scrolling monospace tail that stays
 * at the newest lines (the log grows in time, the user reads from the
 * bottom). Copy works on the filtered tail; Clear confirms in the
 * destination. Reading happens in the destination (IO) - this composable is
 * pure presentation.
 */
@Composable
internal fun LogSection(
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    fileLabels: List<String>,
    fileSelected: Int,
    onFileSelected: (Int) -> Unit,
    filterLabels: List<String>,
    filterSelected: Int,
    onFilterSelected: (Int) -> Unit,
    lines: List<String>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    val logScroll = rememberScrollState(initial = Int.MAX_VALUE)
    // Stick to the newest lines: on first open (initial value clamped at
    // layout) and after every fresh tail.
    LaunchedEffect(visible, lines) {
        if (visible) logScroll.animateScrollTo(logScroll.maxValue)
    }

    Column {
        Text(
            text = stringResource(Res.string.log_section),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(Res.string.log_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            fileLabels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = fileSelected == index,
                    onClick = { if (fileSelected != index) onFileSelected(index) },
                    shape = SegmentedButtonDefaults.itemShape(index, fileLabels.size),
                    modifier = Modifier.weight(1f),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            filterLabels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = filterSelected == index,
                    onClick = { if (filterSelected != index) onFilterSelected(index) },
                    shape = SegmentedButtonDefaults.itemShape(index, filterLabels.size),
                    modifier = Modifier.weight(1f),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onVisibleChange(!visible) },
                modifier = Modifier.weight(1f).a11yTarget(),
            ) {
                Text(stringResource(if (visible) Res.string.log_hide else Res.string.log_show))
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = onCopy,
                enabled = visible && lines.isNotEmpty(),
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(Res.string.log_copy)) }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = onClear,
                enabled = visible,
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(Res.string.log_clear))
            }
        }
        if (visible) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .pcVerticalScroll(logScroll),
            ) {
                Text(
                    text = if (lines.isEmpty()) {
                        stringResource(Res.string.log_empty)
                    } else {
                        lines.joinToString("\n")
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A masked API-key field with a show/hide toggle and a clear
 * action. Persistence happens at every change (the value is a short
 * local settings string, not user data). The field owns a
 * `TextFieldState`; the callers keep the plain String API, synced both
 * ways (typing reports out, a clear or reload from outside writes in).
 */
@Composable
internal fun ApiKeyField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    /** false = the last change could not be stored: the field says so. */
    stored: Boolean = true,
) {
    var visible by remember { mutableStateOf(false) }
    // Not the saveable one: it would write the secret into the activity's saved state.
    val state = remember { TextFieldState(value) }
    if (visible) SecureWhileShown()
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    // Texts reported out whose echo has not come back yet: an incoming
    // value matching one is that echo, not an outside write - writing it
    // in would drop a key typed before the echo arrived.
    val reported = remember { ArrayDeque<String>() }
    LaunchedEffect(value) {
        val echo = reported.indexOf(value)
        if (echo >= 0) {
            repeat(echo + 1) { reported.removeFirst() }
        } else if (state.text.toString() != value) {
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect {
            if (it != currentValue) {
                reported.addLast(it)
                currentOnValueChange(it)
            }
        }
    }
    SecureTextField(
        state = state,
        label = { Text(label) },
        textObfuscationMode =
            if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        trailingIcon = {
            // Text toggle (the icons-core set of the current BOM carries no
            // visibility glyph; the word is clearer in any locale).
            TextButton(
                onClick = { visible = !visible },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(if (visible) Res.string.hide_key else Res.string.show_key))
            }
        },
        isError = !stored,
        supportingText = if (stored) null else {
            { Text(stringResource(Res.string.key_not_stored)) }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    if (value.isNotEmpty()) {
        TextButton(onClick = onClear, modifier = Modifier.a11yTarget()) {
            Text(stringResource(Res.string.clear_key))
        }
    }
}

/**
 * Debug builds only: the core log at VERBOSE until the app restarts. The
 * per-merchant recurring verdicts log there - they name merchants and
 * amounts, so a release build never offers it. The core holds the level.
 */
@Composable
internal fun VerboseCoreLogSwitch() {
    val scope = rememberCoroutineScope()
    var level by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) { level = coreAnswer { CoreService.coreLogLevel() } }
    SwitchRow(
        label = stringResource(Res.string.log_verbose_core),
        supporting = stringResource(Res.string.log_verbose_core_help),
        checked = level == LOG_LEVEL_VERBOSE,
        enabled = level != null,
        onCheckedChange = { on ->
            scope.launch {
                level = coreOrBusy { CoreService.coreLogLevel(if (on) LOG_LEVEL_VERBOSE else LOG_LEVEL_DEBUG) } ?: level
            }
        },
    )
}

private const val LOG_LEVEL_VERBOSE = 2
private const val LOG_LEVEL_DEBUG = 3

@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    /** The explanation under the short title; null = none. */
    supporting: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The whole row toggles, so the label is the switch's accessible name.
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            if (supporting != null) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
}
