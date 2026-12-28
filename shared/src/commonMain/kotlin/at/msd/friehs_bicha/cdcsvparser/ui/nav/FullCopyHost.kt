package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.core.FullCopy
import at.msd.friehs_bicha.cdcsvparser.core.EntryMerge
import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.core.SaveHistory
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.core_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state_not_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_not_one
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_not_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_nothing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_saved
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_too_new
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_done
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_done_partly
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_nothing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.merge_nothing_taken
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.EarlierStateDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.EntryMergeDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.FullCopyActions
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.FullCopyOpenDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.FullCopySaveDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.settings.stateNames
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import at.msd.friehs_bicha.cdcsvparser.ui.platform.buildName
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SaveTarget
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFilePicker
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFileSaver
import at.msd.friehs_bicha.cdcsvparser.util.ExportFileNaming
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.localDateTimeOf
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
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

        /** What to take over of a copy's entries. */
        class AskMerge(val plan: EntryMerge.Plan) : CopyStep

        /** Which of [states] to go back to. */
        class AskEarlier(val states: List<SaveHistory.State>) : CopyStep

        /** The password of the picked copy [header]. */
        class AskOpen(val header: FullCopyFile.Header, val wrongPassword: Boolean = false) : CopyStep {
            /** When this device was last edited by hand, if that is not in the copy. */
            val editedSinceMs: Long? = StartupPrefs.lastEditMs.takeIf { it > header.createdMs }
        }
    }

    var copyStep by mutableStateOf<CopyStep?>(null); private set

    /** How the last opening ended, until the screen has told it ([outcomeTold]). */
    var outcome by mutableStateOf<StringResource?>(null); private set
    private var pendingCopy: ByteArray? = null

    fun askNewCopy() { copyStep = CopyStep.AskNew }
    fun closeCopy() { copyStep = null }

    /** null = there is a state to choose, else what to tell. */
    suspend fun askEarlier(): StringResource? {
        val states = withContext(Dispatchers.IO) { SaveHistory.states() }
        if (states.isEmpty()) return Res.string.earlier_state_none
        copyStep = CopyStep.AskEarlier(states)
        return null
    }

    /** Ends in [outcome]. */
    fun goBackTo(state: SaveHistory.State) {
        copyStep = CopyStep.Working
        viewModelScope.launch {
            outcome = try {
                if (FullCopy.goBackTo(state) == FullCopy.Opened.DONE) {
                    StartupPrefs.lastEditMs = state.takenMs
                    Res.string.earlier_state_opened
                } else {
                    Res.string.earlier_state_not_opened
                }
            } catch (e: CoreBusyException) {
                Res.string.core_busy
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FileLog.e("Settings-Copy", "Going back failed: ${e::class.simpleName}: ${e.message}")
                Res.string.earlier_state_not_opened
            } finally {
                copyStep = null
            }
        }
    }

    fun outcomeTold() { outcome = null }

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
        val bytes = pendingCopy
        pendingCopy = null
        if (target == null) return null
        // The process ended behind the system's save page, which has made an empty file: the password is gone, so is the copy.
        if (bytes == null) return Res.string.full_copy_save_failed
        return try {
            // Read again: it may be the only backup, and a cloud folder can store less than it was given.
            val whole = withContext(Dispatchers.IO) {
                target.write(bytes)
                target.read().contentEquals(bytes)
            }
            if (!whole) FileLog.e("Settings-Copy", "The written copy reads back differently.")
            if (whole) Res.string.full_copy_saved else Res.string.full_copy_save_failed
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
            is FullCopyFile.Look.Ok -> null.also {
                FileLog.i("Settings-Copy", "The picked copy was made by build ${look.header.build.ifEmpty { "unknown" }}, this is ${buildName.ifEmpty { "unknown" }}.")
                copyStep = CopyStep.AskOpen(look.header)
            }
            FullCopyFile.Look.TooNew -> Res.string.full_copy_too_new
            FullCopyFile.Look.NoCopy -> Res.string.full_copy_not_one
        }
    }

    /** Ends in [outcome], or asks again after a wrong password. Here, not in the screen: a new font size replaces that one meanwhile. */
    fun openCopy(header: FullCopyFile.Header, password: String) {
        copyStep = CopyStep.Working
        viewModelScope.launch {
            var next: CopyStep? = null
            try {
                val content = withContext(Dispatchers.Default) { passwordCipher?.let { FullCopyFile.open(header, password, it) } }
                if (content == null) next = CopyStep.AskOpen(header, wrongPassword = true) else outcome = exchange(content, header.createdMs)
            } catch (e: CoreBusyException) {
                outcome = Res.string.core_busy
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FileLog.e("Settings-Copy", "Opening the copy failed: ${e::class.simpleName}: ${e.message}")
                outcome = Res.string.full_copy_not_opened
            } finally {
                copyStep = next
            }
        }
    }

    /** Compares the copy's entries with this device's; asks what to take, or ends in [outcome]. */
    fun compareEntries(header: FullCopyFile.Header, password: String) = work(Res.string.full_copy_not_opened) {
        val content = withContext(Dispatchers.Default) { passwordCipher?.let { FullCopyFile.open(header, password, it) } }
        if (content == null) {
            CopyStep.AskOpen(header, wrongPassword = true)
        } else {
            val plan = FullCopy.compareEntries(content)
            when {
                plan == null -> null.also { outcome = Res.string.full_copy_not_opened }
                plan.isEmpty -> null.also { outcome = Res.string.merge_nothing }
                else -> CopyStep.AskMerge(plan)
            }
        }
    }

    fun takeEntries(entries: List<EntryMerge.Entry>, declined: List<EntryMerge.Entry>) = work(Res.string.merge_failed) {
        val refused = FullCopy.takeEntries(entries, declined)
        outcome = if (entries.isEmpty()) Res.string.merge_nothing_taken else when (refused) {
            null -> Res.string.merge_failed
            0 -> Res.string.merge_done
            else -> Res.string.merge_done_partly
        }
        null
    }

    /** Runs [step] behind the progress dialog; it answers the next step, null = done. */
    private fun work(failed: StringResource, step: suspend () -> CopyStep?) {
        copyStep = CopyStep.Working
        viewModelScope.launch {
            var next: CopyStep? = null
            try {
                next = step()
            } catch (e: CoreBusyException) {
                outcome = Res.string.core_busy
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FileLog.e("Settings-Copy", "Merging the copy failed: ${e::class.simpleName}: ${e.message}")
                outcome = failed
            } finally {
                copyStep = next
            }
        }
    }

    private suspend fun exchange(content: FullCopyFile.Content, createdMs: Long): StringResource {
        if (FullCopy.open(content) == FullCopy.Opened.NOTHING_CHANGED) return Res.string.full_copy_not_opened
        // The entries are the copy's now, as old as it is.
        StartupPrefs.lastEditMs = createdMs
        return Res.string.full_copy_opened
    }
}

/**
 * The two halves of a full copy with their pickers and dialogs, for the screen
 * that offers them. null = not offered: the platform has no cipher, or no data
 * is kept (nothing is stored to copy, and nothing may be). [shellScope] outlives the screen: a copy is written on when it is left.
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
    LaunchedEffect(viewModel.outcome) {
        val outcome = viewModel.outcome ?: return@LaunchedEffect
        if (outcome == Res.string.full_copy_opened || outcome == Res.string.earlier_state_opened) onOpened()
        shellScope.launch { tell(outcome) }
        viewModel.outcomeTold()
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
        is FullCopyViewModel.CopyStep.AskMerge -> EntryMergeDialog(step.plan, onTake = viewModel::takeEntries, onDismiss = viewModel::closeCopy)
        is FullCopyViewModel.CopyStep.AskEarlier -> EarlierStateDialog(
            days = stateNames(step.states.map { localDateTimeOf(it.takenMs) }),
            onGoBack = { viewModel.goBackTo(step.states[it]) },
            onDismiss = viewModel::closeCopy,
        )
        is FullCopyViewModel.CopyStep.AskOpen -> FullCopyOpenDialog(
            day = DateFormats.dayTime(localDateTimeOf(step.header.createdMs)),
            editedSince = step.editedSinceMs?.let { DateFormats.dayTime(localDateTimeOf(it)) },
            wrongPassword = step.wrongPassword,
            onOpen = { password -> viewModel.openCopy(step.header, password) },
            onMerge = { password -> viewModel.compareEntries(step.header, password) },
            onDismiss = viewModel::closeCopy,
        )
    }
    return FullCopyActions(viewModel::askNewCopy, pick, onGoBack = { shellScope.launch { viewModel.askEarlier()?.let { tell(it) } } })
}
