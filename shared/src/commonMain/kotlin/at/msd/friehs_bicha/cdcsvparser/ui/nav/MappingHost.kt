package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.LlmClient
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.app.MappingGuess
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.app.MappingSuggest
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.MappedImport
import at.msd.friehs_bicha.cdcsvparser.core.builtinProfiles
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.mappingPreview
import at.msd.friehs_bicha.cdcsvparser.core.userProfiles
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_default_name
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.MappingActions
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.MappingDialog
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SecureWhileShown
import at.msd.friehs_bicha.cdcsvparser.util.TEXT_CHARSETS
import at.msd.friehs_bicha.cdcsvparser.util.UTF8
import at.msd.friehs_bicha.cdcsvparser.util.decodeText
import at.msd.friehs_bicha.cdcsvparser.util.detectCharset
import at.msd.friehs_bicha.cdcsvparser.util.readBytes
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path
import org.jetbrains.compose.resources.stringResource

/**
 * The mapping editor for a stored [file] the app has no parser for:
 * Import stages the profile for the file and starts its import as a
 * mapped CSV (a file read in another encoding is rewritten as UTF-8 first,
 * the encoding the import reads). [onSupportedExport] = the user says it is
 * one of the known exports (the type picker takes over).
 */
@Composable
fun MappingHost(
    file: Path,
    dedupNote: Boolean,
    /** The id of the profile being built; the same one after a rotation. */
    draftId: String,
    onDispatched: () -> Unit,
    /** The stored copy could not be rewritten in the chosen encoding: nothing was imported. */
    onStoreFailed: () -> Unit,
    onSupportedExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The editor and its dialogs take the flag of the window below them, whichever page that shows.
    SecureWhileShown()
    val scope = rememberCoroutineScope()
    val bytes by produceState<ByteArray?>(null, file) {
        value = withContext(Dispatchers.IO) { ImportDispatch.originalOf(file.name) ?: runCatching { file.readBytes() }.getOrNull() ?: ByteArray(0) }
    }
    val raw = bytes ?: return
    // The stored file is the pick read this way.
    val stored = remember(raw) { detectCharset(raw) }
    val original = remember(raw) { ImportDispatch.originalOf(file.name) != null }
    // With the choice: whether it was made for the picked bytes, which a killed process no longer has.
    var chosen by rememberSaveable(draftId) { mutableStateOf<String?>(null) }
    var chosenForOriginal by rememberSaveable(draftId) { mutableStateOf(original) }
    val charset = startCharset(chosen, chosenForOriginal, original, stored)
    val lines = remember(raw, charset) { decodeText(raw, charset).removePrefix("\uFEFF").lines().dropLastWhile { it.isBlank() } }
    val defaultName = stringResource(Res.string.mapping_default_name)
    val initial = remember(raw) { MappingGuess.guess(lines, draftId, defaultName) }
    val endpoint = remember { LlmClient.configured() }
    val templates by produceState(emptyList<MappingProfile>()) {
        value = coreAnswer { CoreService.builtinProfiles() + CoreService.userProfiles() }
    }
    val actions = remember(lines, endpoint, templates) {
        MappingActions(
            preview = { profile -> coreAnswer { CoreService.mappingPreview(lines, profile) } },
            suggest = endpoint?.let { e ->
                { system, user ->
                    withContext(Dispatchers.IO) {
                        when (val reply = LlmClient.send(e, system, user)) {
                            is LlmSummary.Reply.Text -> Result.success(reply.text)
                            is LlmSummary.Reply.Failed -> Result.failure(IllegalStateException(reply.message))
                            else -> Result.failure(IllegalStateException("refused"))
                        }
                    }
                }
            },
            suggestHost = endpoint?.let { MappingSuggest.hostOf(it) },
            templates = templates,
        )
    }
    MappingDialog(
        lines = lines,
        initial = initial,
        charsets = TEXT_CHARSETS,
        charset = charset,
        onCharset = {
            chosen = it
            chosenForOriginal = original
        },
        actions = actions,
        onImport = { profile: MappingProfile ->
            scope.launch {
                if (charset != stored) {
                    val written = withContext(Dispatchers.IO) {
                        runCatching { file.writeAtomic(lines.joinToString("\n", postfix = "\n")) }
                            .onFailure { FileLog.e("MappingHost", "Rewriting ${file.name} as UTF-8 failed: $it") }.isSuccess
                    }
                    // Importing the copy read the other way would book what the preview did not show.
                    if (!written) {
                        onStoreFailed()
                        return@launch
                    }
                }
                MappedImport.stage(file.name, profile)
                ImportDispatch.importStored(file, dedupNote, AppType.Custom)
                onDispatched()
            }
        },
        onSupportedExport = onSupportedExport,
        onDismiss = onDismiss,
    )
}

/**
 * The encoding the editor reads the file in: the user's [chosen] one, else the
 * file's own ([stored]). [chosenForOriginal] / [original] = the choice was made
 * for, and the bytes now are, the picked file and not its stored copy.
 */
internal fun startCharset(chosen: String?, chosenForOriginal: Boolean, original: Boolean, stored: String): String =
    chosen?.takeIf { !chosenForOriginal || original } ?: stored
