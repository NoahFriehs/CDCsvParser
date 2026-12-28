package at.msd.friehs_bicha.cdcsvparser.ui.compose.importing

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.MappingGuess
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.builtinProfiles
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.deleteProfile
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.core.userProfiles
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.core_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_builtin
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_columns
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_copied
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_copy_suffix
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_delete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_delete_text
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_delete_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_duplicate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_edit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_paste
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_paste_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_paste_exists
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_paste_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_paste_replace
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_rename
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_share
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_unverified
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AppSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberFullSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSaveOnce
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberClipboard
import at.msd.friehs_bicha.cdcsvparser.util.nowMs
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The saved mapping profiles: rename, delete (rows imported with one stay),
 * copy as text and paste one, and copy a built-in profile to adjust it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportProfilesSheet(onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val copy = rememberClipboard()
    var version by remember { mutableIntStateOf(0) }
    var user by remember { mutableStateOf(emptyList<MappingProfile>()) }
    var builtins by remember { mutableStateOf(emptyList<MappingProfile>()) }
    var loaded by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<MappingProfile?>(null) }
    var deleting by remember { mutableStateOf<MappingProfile?>(null) }
    var editing by remember { mutableStateOf<MappingProfile?>(null) }
    var editError by remember { mutableStateOf<String?>(null) }
    var pasting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var pasted by remember { mutableStateOf<MappingProfile?>(null) }
    val copied = stringResource(Res.string.profiles_copied)
    val invalid = stringResource(Res.string.profiles_paste_invalid)
    val notSaved = stringResource(Res.string.mapping_save_failed)
    val busy = stringResource(Res.string.core_busy)
    val copySuffix = stringResource(Res.string.profiles_copy_suffix)
    LaunchedEffect(version) {
        val (own, builtin) = coreAnswer { CoreService.userProfiles() to CoreService.builtinProfiles() }
        user = own
        builtins = builtin
        loaded = true
    }
    // A busy core answers late: every further tap would store one more copy.
    val saveOnce = rememberSaveOnce()
    fun save(profile: MappingProfile, after: () -> Unit = {}) {
        saveOnce {
            val ok = coreOrBusy { CoreService.sheetUpsert(profile.toLine()) } ?: return@saveOnce
            after()
            if (!ok) message = invalid
            version++
        }
    }

    AppSheet(onDismiss, rememberFullSheet()) {
        Column(
            modifier = Modifier
                .pcVerticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            Text(stringResource(Res.string.profiles_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(Res.string.profiles_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            if (user.isEmpty()) {
                Text(
                    stringResource(if (loaded) Res.string.profiles_empty else Res.string.tax_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            user.forEach { profile ->
                ProfileRow(profile, builtIn = false) {
                    TextButton(onClick = { editing = profile }) { Text(stringResource(Res.string.profiles_edit)) }
                    TextButton(onClick = { renaming = profile }) { Text(stringResource(Res.string.profiles_rename)) }
                    TextButton(onClick = {
                        if (copy("profile", profile.toLine())) message = copied
                    }) { Text(stringResource(Res.string.profiles_share)) }
                    TextButton(onClick = { deleting = profile }) {
                        Text(stringResource(Res.string.profiles_delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            builtins.forEach { profile ->
                ProfileRow(profile, builtIn = true) {
                    TextButton(enabled = !saveOnce.saving, onClick = {
                        save(profile.copy(id = "u${nowMs()}", name = profile.name + copySuffix))
                    }) { Text(stringResource(Res.string.profiles_duplicate)) }
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { pasting = true }) { Text(stringResource(Res.string.profiles_paste)) }
            message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    editing?.let { profile ->
        // The saved profile without its file: its header keeps the columns pickable.
        MappingDialog(
            lines = remember(profile) { MappingGuess.linesOf(profile) },
            initial = profile,
            charsets = listOf("UTF-8"),
            charset = "UTF-8",
            onCharset = {},
            actions = remember { MappingActions(preview = { null }, suggest = null, suggestHost = null) },
            // The editor closes once the core took the profile: a refused one keeps the edits.
            onImport = { edited ->
                scope.launch {
                    editError = null
                    when (coreOrBusy { CoreService.sheetUpsert(edited.toLine()) }) {
                        true -> {
                            editing = null
                            version++
                        }
                        false -> editError = notSaved
                        null -> editError = busy
                    }
                }
            },
            onSupportedExport = {},
            onDismiss = {
                editing = null
                editError = null
            },
            editOnly = true,
            saveError = editError,
        )
    }
    renaming?.let { profile ->
        TextDialog(
            title = stringResource(Res.string.profiles_rename),
            initial = profile.name,
            // Open until the core answered: another save may still run, and the typed name would be gone.
            saving = saveOnce.saving,
            onDismiss = { renaming = null },
            onConfirm = { name ->
                if (name.isBlank()) renaming = null
                else save(profile.copy(name = MappingProfile.clippedName(name.trim()))) { renaming = null }
            },
        )
    }
    pasting.takeIf { it }?.let {
        TextDialog(
            title = stringResource(Res.string.profiles_paste),
            initial = "",
            saving = saveOnce.saving,
            onDismiss = { pasting = false },
            onConfirm = { text ->
                val profile = MappingProfile.fromLine(text.trim())
                message = null
                when {
                    profile == null -> {
                        pasting = false
                        message = invalid
                    }
                    // Its id names the stored one: saving would replace that without a word.
                    user.any { it.id == profile.id } -> {
                        pasting = false
                        pasted = profile
                    }
                    else -> save(profile) { pasting = false }
                }
            },
        )
    }
    pasted?.let { profile ->
        AlertDialog(
            onDismissRequest = { pasted = null },
            title = { Text(stringResource(Res.string.profiles_paste)) },
            text = { Text(stringResource(Res.string.profiles_paste_exists, user.firstOrNull { it.id == profile.id }?.name.orEmpty())) },
            confirmButton = {
                TextButton(enabled = !saveOnce.saving, onClick = { save(profile.copy(id = "u${nowMs()}")) { pasted = null } }) { Text(stringResource(Res.string.profiles_paste_add)) }
            },
            dismissButton = {
                TextButton(enabled = !saveOnce.saving, onClick = { save(profile) { pasted = null } }) { Text(stringResource(Res.string.profiles_paste_replace)) }
            },
        )
    }
    deleting?.let { profile ->
        ConfirmDialog(
            title = stringResource(Res.string.profiles_delete_title),
            text = stringResource(Res.string.profiles_delete_text),
            confirmLabel = stringResource(Res.string.profiles_delete),
            destructive = true,
            onConfirm = {
                scope.launch {
                    val ok = coreOrBusy { CoreService.deleteProfile(profile.id) } ?: return@launch
                    message = if (ok) null else notSaved
                    version++
                }
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun ProfileRow(profile: MappingProfile, builtIn: Boolean, actions: @Composable () -> Unit) {
    Column(Modifier.padding(vertical = 6.dp)) {
        Text(profile.name, style = MaterialTheme.typography.bodyLarge)
        val details = buildList {
            if (builtIn) add(stringResource(Res.string.profiles_builtin))
            add(pluralStringResource(Res.plurals.profiles_columns, profile.columns.size, profile.columns.size))
            if (!profile.verified) add(stringResource(Res.string.profiles_unverified))
        }
        Text(
            details.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Four actions do not fit one phone row: they wrap instead of losing Delete off the edge.
        FlowRow { actions() }
        HorizontalDivider()
    }
}

@Composable
private fun TextDialog(title: String, initial: String, saving: Boolean, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            TextField(value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(enabled = !saving, onClick = { onConfirm(text) }) { Text(stringResource(Res.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
