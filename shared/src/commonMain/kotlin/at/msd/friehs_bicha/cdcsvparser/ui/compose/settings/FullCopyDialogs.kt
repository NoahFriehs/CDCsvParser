package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state_go
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_continue
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_edited_since
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_password
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_password_again
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_password_differs
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_password_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_replace
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_replace_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_replace_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_wrong_password
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_open
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SecureWhileShown
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.stringResource

/** The shortest password a full copy takes: the file lies wherever the user puts it, and can be tried without end. */
internal const val MIN_COPY_PASSWORD = 8

/** Asks for the password of a new copy, twice: a typing error would lock the file for good. */
@Composable
internal fun FullCopySaveDialog(onSave: (password: String) -> Unit, onDismiss: () -> Unit) {
    // Plain remember: the saveable one would write the password into the activity's saved state.
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    // From the start, not with "Show": a dialog takes the flag over only when it is composed as a whole.
    SecureWhileShown()
    val problem = when {
        password.length < MIN_COPY_PASSWORD -> Res.string.full_copy_password_short
        again.isNotEmpty() && again != password -> Res.string.full_copy_password_differs
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.full_copy_save)) },
        text = {
            Column(Modifier.pcVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.full_copy_save_note))
                ApiKeyField(stringResource(Res.string.full_copy_password), password, { password = it }, { password = "" })
                ApiKeyField(stringResource(Res.string.full_copy_password_again), again, { again = it }, { again = "" })
                problem?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(password) },
                enabled = problem == null && again == password,
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(Res.string.full_copy_continue)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.cancel)) } },
    )
}

/** Asks for the password of a picked copy of [day] and names what opening it replaces. */
@Composable
internal fun FullCopyOpenDialog(
    day: String,
    /** When this device was last edited by hand after the copy was made; null = it was not. */
    editedSince: String?,
    wrongPassword: Boolean,
    onOpen: (password: String) -> Unit,
    /** Only the entries made by hand, beside the ones here. */
    onMerge: (password: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    SecureWhileShown()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.full_copy_replace_title)) },
        text = {
            Column(Modifier.pcVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.full_copy_replace_note, day))
                if (editedSince != null) Text(stringResource(Res.string.full_copy_edited_since, editedSince), color = MaterialTheme.colorScheme.error)
                Text(stringResource(Res.string.merge_hint))
                ApiKeyField(stringResource(Res.string.full_copy_password), password, { password = it }, { password = "" })
                if (wrongPassword) {
                    Text(
                        stringResource(Res.string.full_copy_wrong_password),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onOpen(password) }, enabled = password.isNotEmpty(), modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.full_copy_replace), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.cancel)) }
            TextButton(onClick = { onMerge(password) }, enabled = password.isNotEmpty(), modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.merge_open))
            }
        },
    )
}

/** When each state was made; the seconds only where two would read the same. */
internal fun stateNames(times: List<LocalDateTime>, localeTag: String? = null): List<String> {
    val names = times.map { DateFormats.dayTime(it, localeTag) }
    return names.mapIndexed { i, name -> if (names.count { it == name } > 1) "$name (${times[i].second} s)" else name }
}

/** Asks which of [days] (the newest first) to go back to. */
@Composable
internal fun EarlierStateDialog(days: List<String>, onGoBack: (index: Int) -> Unit, onDismiss: () -> Unit) {
    var chosen by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.earlier_state)) },
        text = {
            Column(Modifier.pcVerticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.earlier_state_note))
                Column(Modifier.selectableGroup()) {
                    days.forEachIndexed { index, day ->
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected = index == chosen, role = Role.RadioButton, onClick = { chosen = index }),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = index == chosen, onClick = null)
                            Text(day, Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onGoBack(chosen) }, modifier = Modifier.a11yTarget()) {
                Text(stringResource(Res.string.earlier_state_go), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.cancel)) } },
    )
}
