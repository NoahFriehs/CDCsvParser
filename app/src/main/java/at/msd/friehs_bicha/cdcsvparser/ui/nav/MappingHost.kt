package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.app.LlmClient
import at.msd.friehs_bicha.cdcsvparser.app.LlmSummary
import at.msd.friehs_bicha.cdcsvparser.app.MappingGuess
import at.msd.friehs_bicha.cdcsvparser.app.MappingProfile
import at.msd.friehs_bicha.cdcsvparser.app.MappingSuggest
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.MappedImport
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.mapping_default_name
import at.msd.friehs_bicha.cdcsvparser.ui.compose.MappingActions
import at.msd.friehs_bicha.cdcsvparser.ui.compose.MappingDialog
import at.msd.friehs_bicha.cdcsvparser.util.writeAtomic
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private const val UTF8 = "UTF-8"
private const val CP1252 = "windows-1252"
private const val UTF16LE = "UTF-16LE"
private const val UTF16BE = "UTF-16BE"
private val CHARSETS = listOf(UTF8, CP1252, UTF16LE, UTF16BE)

/**
 * UTF-16 by its byte order mark (Austrian bank apps export it; without the
 * check it "decodes" as Windows-1252 with a NUL between the letters), UTF-8
 * when the bytes are valid UTF-8, else the Windows code page German bank
 * exports use. The UTF-16 decoders keep the mark as U+FEFF, which every
 * reader strips like a UTF-8 one.
 */
internal fun detectCharset(bytes: ByteArray): String = when {
    bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> UTF16LE
    bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> UTF16BE
    else -> utf8OrCp1252(bytes)
}

private fun utf8OrCp1252(bytes: ByteArray): String = try {
    Charsets.UTF_8.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
        .decode(ByteBuffer.wrap(bytes))
    UTF8
} catch (e: CharacterCodingException) {
    CP1252
}

/**
 * The mapping editor for a stored [file] the app has no parser for:
 * Import stages the profile for the file and starts its import as a
 * mapped CSV (a file read in another encoding is rewritten as UTF-8 first,
 * the encoding the import reads). [onSupportedExport] = the user says it is
 * one of the known exports (the type picker takes over).
 */
@Composable
fun MappingHost(
    file: File,
    dedupNote: Boolean,
    onDispatched: () -> Unit,
    onSupportedExport: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bytes by produceState<ByteArray?>(null, file) {
        value = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrNull() ?: ByteArray(0) }
    }
    val raw = bytes ?: return
    var charset by remember(raw) { mutableStateOf(detectCharset(raw)) }
    val lines = remember(raw, charset) { String(raw, Charset.forName(charset)).removePrefix("\uFEFF").lines().dropLastWhile { it.isBlank() } }
    val defaultName = stringResource(Res.string.mapping_default_name)
    val initial = remember(raw) { MappingGuess.guess(lines, "u${System.currentTimeMillis()}", defaultName) }
    val endpoint = remember { LlmClient.configured() }
    val templates by produceState(emptyList<MappingProfile>()) {
        value = coreOrBusy { CoreService.builtinProfiles() + CoreService.userProfiles() }.orEmpty()
    }
    val actions = remember(lines, endpoint, templates) {
        MappingActions(
            preview = { profile -> coreOrBusy { CoreService.mappingPreview(lines, profile) } },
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
        charsets = CHARSETS,
        charset = charset,
        onCharset = { charset = it },
        actions = actions,
        onImport = { profile: MappingProfile ->
            scope.launch {
                if (charset != UTF8) {
                    withContext(Dispatchers.IO) {
                        runCatching { file.writeAtomic(lines.joinToString("\n", postfix = "\n")) }
                            .onFailure { FileLog.e("MappingHost", "Rewriting ${file.name} as UTF-8 failed: $it") }
                    }
                }
                MappedImport.stage(file.name, profile)
                ImportDispatch.importStored(context, file, dedupNote, AppType.Custom)
                onDispatched()
            }
        },
        onSupportedExport = onSupportedExport,
        onDismiss = onDismiss,
    )
}
