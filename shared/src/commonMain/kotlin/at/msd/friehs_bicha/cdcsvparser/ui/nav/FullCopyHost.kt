package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.core.FullCopy
import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.core_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_not_one
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_not_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_nothing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_saved
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_too_new
import at.msd.friehs_bicha.cdcsvparser.ui.compose.BenchmarkChoice
import at.msd.friehs_bicha.cdcsvparser.ui.compose.FullCopyActions
import at.msd.friehs_bicha.cdcsvparser.ui.compose.FullCopyOpenDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.FullCopySaveDialog
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SaveTarget
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFilePicker
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFileSaver
import at.msd.friehs_bicha.cdcsvparser.util.ExportFileNaming
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.localDateTimeOf
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** Saving and opening a full copy, step by step; in a view model, or a rotation would forget the picked file. */
class FullCopyViewModel : ViewModel() {

    /** What the full copy asks for or does. */
    sealed interface CopyStep {
        /** The password of a new copy. */
        data object AskNew : CopyStep
        data object Working : CopyStep

        /** The password of the picked copy [header]. */
        class AskOpen(val header: FullCopyFile.Header, val wrongPassword: Boolean = false) : CopyStep
    }

    var copyStep by mutableStateOf<CopyStep?>(null); private set
    private var pendingCopy: ByteArray? = null

    fun askNewCopy() { copyStep = CopyStep.AskNew }
    fun closeCopy() { copyStep = null }

    /** Builds the copy, kept for [writeCopy]; null = it waits for a place, else what to tell. */
    suspend fun makeCopy(password: String): StringResource? {
        copyStep = CopyStep.Working
        pendingCopy = try {
            passwordCipher?.let { FullCopy.create(password, it) }
        } catch (e: CoreBusyException) {
            copyStep = null
            return Res.string.core_busy
        } catch (e: Exception) {
            FileLog.e("Settings-Copy", "Building the copy failed: ${e::class.simpleName}: ${e.message}")
            copyStep = null
            return Res.string.full_copy_save_failed
        }
        copyStep = null
        return if (pendingCopy == null) Res.string.full_copy_nothing else null
    }

    /** null = the user chose no place. */
    suspend fun writeCopy(target: SaveTarget?): StringResource? {
        val bytes = pendingCopy ?: return null
        pendingCopy = null
        if (target == null) return null
        return try {
            withContext(Dispatchers.IO) { target.write(bytes) }
            Res.string.full_copy_saved
        } catch (e: Exception) {
            FileLog.e("Settings-Copy", "Writing the copy failed: ${e.message}")
            Res.string.full_copy_save_failed
        }
    }

    /** Looks at the picked file and asks for its password, or answers why not. */
    suspend fun lookAtCopy(file: PickedFile): StringResource? {
        val look = withContext(Dispatchers.IO) {
            runCatching { FullCopyFile.look(file.readBytes()) }.getOrDefault(FullCopyFile.Look.NoCopy)
        }
        return when (look) {
            is FullCopyFile.Look.Ok -> null.also { copyStep = CopyStep.AskOpen(look.header) }
            FullCopyFile.Look.TooNew -> Res.string.full_copy_too_new
            FullCopyFile.Look.NoCopy -> Res.string.full_copy_not_one
        }
    }

    /** null = wrong password: the dialog asks again. */
    suspend fun openCopy(header: FullCopyFile.Header, password: String): StringResource? {
        copyStep = CopyStep.Working
        val content = withContext(Dispatchers.Default) { passwordCipher?.let { FullCopyFile.open(header, password, it) } }
        if (content == null) {
            copyStep = CopyStep.AskOpen(header, wrongPassword = true)
            return null
        }
        val opened = try {
            FullCopy.open(content)
        } catch (e: CoreBusyException) {
            copyStep = null
            return Res.string.core_busy
        }
        copyStep = null
        if (opened == FullCopy.Opened.NOTHING_CHANGED) return Res.string.full_copy_not_opened
        BenchmarkChoice.reload()
        return Res.string.full_copy_opened
    }
}

/**
 * The two halves of a full copy with their pickers and dialogs, for the screen
 * that offers them. null = not offered: the platform has no cipher, or no data
 * is kept (nothing is stored to copy, and nothing may be). [shellScope] outlives the screen: an exchange goes on when it is left.
 */
@Composable
fun rememberFullCopy(snackbarHostState: SnackbarHostState, shellScope: CoroutineScope, onOpened: () -> Unit = {}): FullCopyActions? {
    val keepsData by LocalData.states.collectAsState()
    if (passwordCipher == null || !keepsData) return null
    val viewModel: FullCopyViewModel = viewModel { FullCopyViewModel() }
    suspend fun tell(text: StringResource) = snackbarHostState.showSnackbar(getString(text), duration = SnackbarDuration.Long)
    val save = rememberFileSaver("application/octet-stream") { target ->
        shellScope.launch { viewModel.writeCopy(target)?.let { tell(it) } }
    }
    val pick = rememberFilePicker { files ->
        files.firstOrNull()?.let { file -> shellScope.launch { viewModel.lookAtCopy(file)?.let { tell(it) } } }
    }
    when (val step = viewModel.copyStep) {
        null -> Unit
        FullCopyViewModel.CopyStep.Working -> ProgressDialog()
        FullCopyViewModel.CopyStep.AskNew -> FullCopySaveDialog(
            onSave = { password ->
                shellScope.launch {
                    val problem = viewModel.makeCopy(password)
                    if (problem != null) tell(problem) else save(ExportFileNaming.copyName(LocalDateTime.now()))
                }
            },
            onDismiss = viewModel::closeCopy,
        )
        is FullCopyViewModel.CopyStep.AskOpen -> FullCopyOpenDialog(
            day = DateFormats.dayTime(localDateTimeOf(step.header.createdMs)),
            wrongPassword = step.wrongPassword,
            onOpen = { password ->
                shellScope.launch {
                    val answer = viewModel.openCopy(step.header, password) ?: return@launch
                    if (answer == Res.string.full_copy_opened) onOpened()
                    tell(answer)
                }
            },
            onDismiss = viewModel::closeCopy,
        )
    }
    return FullCopyActions(viewModel::askNewCopy, pick)
}
