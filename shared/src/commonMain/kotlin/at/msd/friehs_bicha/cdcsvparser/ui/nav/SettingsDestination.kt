package at.msd.friehs_bicha.cdcsvparser.ui.nav

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.core.CloudAccount
import at.msd.friehs_bicha.cdcsvparser.core.CloudBackup
import at.msd.friehs_bicha.cdcsvparser.core.CloudKey
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreBusyException
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.DataWipe
import at.msd.friehs_bicha.cdcsvparser.core.FullCopy
import at.msd.friehs_bicha.cdcsvparser.core.FullCopyFile
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStores
import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.core.cloudAccount
import at.msd.friehs_bicha.cdcsvparser.core.cloudSignedIn
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.deleteAllData
import at.msd.friehs_bicha.cdcsvparser.core.deleteAlone
import at.msd.friehs_bicha.cdcsvparser.core.deletePriceCacheFiles
import at.msd.friehs_bicha.cdcsvparser.core.setKeepNothing
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.logging.LogFilter
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.price.CryptoPricesCryptoCompare
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.account_delete_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.account_delete_offline
import at.msd.friehs_bicha.cdcsvparser.shared.resources.all_data_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.all_data_left
import at.msd.friehs_bicha.cdcsvparser.shared.resources.caches_already_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.caches_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_ask
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_too_large
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_waiting
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_key_model_device
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_key_model_password
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_not_stored
import at.msd.friehs_bicha.cdcsvparser.shared.resources.core_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.deleteQuestion
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_not_ready
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_written
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_not_one
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_not_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_nothing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_opened
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_saved
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_too_new
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_off_done
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_off_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_on_done
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_on_left
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_clear
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_clear_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_clear_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_cleared
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_copied
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_copy_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_file_app
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_file_core
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_filter_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_filter_error
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_filter_warning
import at.msd.friehs_bicha.cdcsvparser.shared.resources.logout
import at.msd.friehs_bicha.cdcsvparser.shared.resources.logoutQuestion
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no
import at.msd.friehs_bicha.cdcsvparser.shared.resources.user_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.user_needs_to_autheticate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.yes
import at.msd.friehs_bicha.cdcsvparser.ui.compose.BenchmarkChoice
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.FullCopyActions
import at.msd.friehs_bicha.cdcsvparser.ui.compose.FullCopyOpenDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.FullCopySaveDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.KeepNothingDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SettingsPage
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SettingsScreen
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.platform.PickedFile
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SaveTarget
import at.msd.friehs_bicha.cdcsvparser.ui.platform.connectedSourcesPage
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberClipboard
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFilePicker
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFileSaver
import at.msd.friehs_bicha.cdcsvparser.util.AppDirs
import at.msd.friehs_bicha.cdcsvparser.util.ExportFileNaming
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.delete
import at.msd.friehs_bicha.cdcsvparser.util.exists
import at.msd.friehs_bicha.cdcsvparser.util.localDateTimeOf
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.passwordCipher
import at.msd.friehs_bicha.cdcsvparser.util.readLines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.io.files.Path
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * Settings state: every toggle/field mirrors its DataStore value (written
 * through on change), plus the log viewer and the cloud-key handling. The
 * screen re-reads the stored values after a wipe so it never shows a
 * deleted value.
 */
class SettingsViewModel(
    /** An API key is stored this long after the last typed letter; 0 = at once. */
    private val keyPauseMs: Long = KEY_PAUSE_MS,
) : ViewModel() {

    var keepLocal by mutableStateOf(false); private set
    var deltaBasis30d by mutableStateOf(false); private set
    var signedIn by mutableStateOf(cloudSignedIn()); private set
    var cgKey by mutableStateOf(""); private set
    var ccKey by mutableStateOf(""); private set
    /** false = the typed key could not be stored: the one before it is still in use. */
    var cgKeyStored by mutableStateOf(true); private set
    var ccKeyStored by mutableStateOf(true); private set
    var cloudKeyModelIndex by mutableIntStateOf(0); private set
    var cloudPassword by mutableStateOf(""); private set
    /** The option the cloud document is under; the shown one can be a choice that waits for Apply. */
    private val cloudKeyModelCommitted: Int get() = if (CloudKeyChange.committed.model == ServicePrefs.KEY_MODEL_PASSWORD) 1 else 0
    val cloudPasswordApplyEnabled: Boolean
        get() = !CloudKeyChange.applying && cloudPassword.isNotEmpty() &&
            (cloudKeyModelIndex != cloudKeyModelCommitted || CloudKeyChange.committed.password != cloudPassword)
    /** "Password" is chosen, the backup still runs under the device key. */
    val cloudPasswordPending: Boolean
        get() = cloudKeyModelIndex == 1 && cloudKeyModelCommitted == 0
    /** What a key change has to say; shown once. */
    val cloudKeyNote: StringResource? get() = CloudKeyChange.note

    var logVisible by mutableStateOf(false); private set
    var logFileIndex by mutableIntStateOf(0); private set
    var logFilterIndex by mutableIntStateOf(0); private set
    var logLines by mutableStateOf<List<String>>(emptyList()); private set

    private var cgSave: Job? = null
    private var ccSave: Job? = null

    init {
        readPreferences()
        // A change an earlier visit of the page started: its outcome is shown here.
        CloudKeyChange.whenDone { readCloudKey() }
    }

    fun readPreferences() {
        CloudBackup.refresh()
        // One switch for both stored flags; a state with only one of them on
        // (from the two-switch screen) counts as on and is completed.
        readKeepLocal()
        if (keepLocal) changeKeepLocal(true)
        deltaBasis30d = UiPrefs.deltaBasis30d
        cgKey = ServicePrefs.coinGeckoApiKey
        ccKey = ServicePrefs.cryptoCompareApiKey
        cgKeyStored = true
        ccKeyStored = true
        readCloudKey()
    }

    private fun readCloudKey() {
        CloudKeyChange.readStored()
        cloudKeyModelIndex = cloudKeyModelCommitted
        cloudPassword = CloudKeyChange.committed.password
    }

    private fun readKeepLocal() {
        keepLocal = StartupPrefs.isDataLocal || StartupPrefs.fastStartEnabled
    }

    fun onStart() {
        signedIn = cloudSignedIn()
        // The list behind a settings page keeps its own state: the page may have changed it.
        readKeepLocal()
    }

    fun changeKeepLocal(value: Boolean) {
        keepLocal = value
        StartupPrefs.isDataLocal = value
        StartupPrefs.fastStartEnabled = value
    }
    fun changeDeltaBasis30d(value: Boolean) { deltaBasis30d = value; UiPrefs.deltaBasis30d = value }
    fun changeCgKey(key: String) {
        cgKey = key
        cgSave = storeAfterPause(cgSave) { cgKeyStored = ServicePrefs.storeCoinGeckoApiKey(key) }
    }

    fun changeCcKey(key: String) {
        ccKey = key
        ccSave = storeAfterPause(ccSave) { ccKeyStored = ServicePrefs.storeCryptoCompareApiKey(key) }
    }

    /** Every write seals and rewrites the secrets file: once per typed key, off the main thread, also when the page closes. */
    private fun storeAfterPause(before: Job?, store: () -> Unit): Job? {
        before?.cancel()
        if (keyPauseMs == 0L) {
            store()
            return null
        }
        return keyScope.launch {
            delay(keyPauseMs)
            store()
        }
    }

    /**
     * The device key takes over at once; the password option is a choice
     * until [applyCloudPassword]: stored without a password, every save
     * would fail.
     */
    fun changeCloudKeyModel(index: Int) {
        if (index == cloudKeyModelIndex || CloudKeyChange.applying) return
        cloudKeyModelIndex = index
        if (index == 0 && cloudKeyModelCommitted == 1) changeCloudKey(CloudKey(ServicePrefs.KEY_MODEL_KEYSTORE, ""))
    }

    /** The typed password stays in the screen until Apply lands it: the stored one is the document's key. */
    fun changeCloudPassword(password: String) {
        cloudPassword = password
    }

    fun applyCloudPassword() {
        if (cloudPasswordApplyEnabled) changeCloudKey(CloudKey(ServicePrefs.KEY_MODEL_PASSWORD, cloudPassword))
    }

    /** A failed switch to the device key goes back to the option in force. */
    private fun changeCloudKey(key: CloudKey) = CloudKeyChange.start(key) { landed ->
        if (!landed && key.model == ServicePrefs.KEY_MODEL_KEYSTORE) cloudKeyModelIndex = cloudKeyModelCommitted
    }

    fun cloudKeyNoteShown() = CloudKeyChange.noteShown()

    /** Deletes the on-disk price caches + the in-memory cache; true = something was deleted. */
    suspend fun deletePriceCaches(): Boolean = withContext(Dispatchers.IO) {
        // A fetch already on the network must not write the deleted caches back.
        WipeEpoch.bump()
        val deleted = deletePriceCacheFiles()
        QuoteStores.clearAll()
        PriceHistoryPass.reset()
        val hadLogos = Path(AppDirs.filesDir, "logos").exists()
        AssetLogos.wipe()
        deleted > 0 || hadLogos
    }

    /** Switches "Keep no data on this device"; the result for the snackbar. */
    suspend fun changeKeepNothing(on: Boolean): StringResource {
        val done = coreOrBusy { CoreService.setKeepNothing(on) } ?: return Res.string.core_busy
        return when {
            !done -> if (on) Res.string.keep_nothing_on_left else Res.string.keep_nothing_off_failed
            on -> Res.string.keep_nothing_on_done
            else -> Res.string.keep_nothing_off_done
        }
    }

    /** The wipe; the result for the snackbar. Busy = nothing was deleted (the core's step runs first). */
    suspend fun deleteAllData(): StringResource {
        // A key still waiting to be stored would come back after the wipe.
        cgSave?.cancel()
        ccSave?.cancel()
        val result = coreOrBusy { CoreService.deleteAllData() } ?: return Res.string.core_busy
        readPreferences()
        BenchmarkChoice.reload()
        return if (result.failed.isEmpty()) Res.string.all_data_deleted else Res.string.all_data_left
    }

    /**
     * Whether the core has something to export. Checked before the
     * document picker opens: the picker creates the file on confirm, so a
     * later "nothing to export" would leave an empty file behind. The
     * export is kept for [exportTo], so the core serializes it once.
     */
    suspend fun exportReady(): ExportState {
        // Wrapped: a busy core answers null, and the shell has said so.
        val csv = coreOrBusy { listOf(CoreService.csvExport()) } ?: return ExportState.BUSY
        pendingExport = csv.single()
        return if (pendingExport != null) ExportState.READY else ExportState.EMPTY
    }

    enum class ExportState { READY, EMPTY, BUSY }

    private var pendingExport: String? = null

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
        readPreferences()
        BenchmarkChoice.reload()
        return Res.string.full_copy_opened
    }

    /** The picker was cancelled: the kept export is not needed. */
    fun dropPendingExport() { pendingExport = null }

    /** Writes the core's CSV export; the snackbar's text, null = the core was busy (already said). */
    suspend fun exportTo(target: SaveTarget): StringResource? {
        val csv = pendingExport.also { pendingExport = null }
            ?: (coreOrBusy { listOf(CoreService.csvExport()) } ?: return null).single()
            ?: return Res.string.export_not_ready
        return try {
            withContext(Dispatchers.IO) { target.write(csv.encodeToByteArray()) }
            Res.string.export_written
        } catch (e: Exception) {
            FileLog.e("Settings-Export", "CSV export write failed: ${e.message}")
            Res.string.export_failed
        }
    }

    fun changeLogVisible(visible: Boolean) { logVisible = visible; refreshLog() }
    fun changeLogFile(index: Int) { logFileIndex = index; refreshLog() }
    fun changeLogFilter(index: Int) { logFilterIndex = index; refreshLog() }

    private fun logFile(fileIndex: Int): Path =
        if (fileIndex == 0) FileLog.getLogFiles() else Path(Core.logFilePath)

    private var logRead: Job? = null

    private fun refreshLog() {
        if (!logVisible) return
        val fileIndex = logFileIndex
        val mode = LogFilter.Mode.values()[logFilterIndex]
        // The older read of the other file must not end last.
        logRead?.cancel()
        logRead = viewModelScope.launch {
            val lines = withContext(Dispatchers.IO) {
                val file = logFile(fileIndex)
                runCatching { file.readLines() }.getOrDefault(emptyList()).takeLast(LOG_TAIL_LINES)
            }
            logLines = LogFilter.filter(lines, mode)
        }
    }

    /**
     * The shown log lines for the clipboard, null = none. A clip travels
     * through one binder transaction (~1 MB): the newest part of a long log.
     */
    fun logText(): String? = logLines.takeIf { it.isNotEmpty() }?.joinToString("\n")?.takeLast(MAX_CLIP_CHARS)

    /** Empties the shown log file and answers with the note to show. */
    suspend fun clearLog(): StringResource {
        val fileIndex = logFileIndex
        val cleared = withContext(Dispatchers.IO) {
            if (fileIndex == 0) {
                FileLog.clearLog()
            } else {
                val file = logFile(1)
                !file.exists() || FileLog.emptyFile(file)
            }
        }
        if (!cleared) return Res.string.log_clear_failed
        logLines = emptyList()
        return Res.string.log_cleared
    }

    /** What a delete-account run did: the snackbar text and whether to sign out. */
    data class AccountDeletion(val message: StringResource, val signOut: Boolean)

    suspend fun deleteAccount(): AccountDeletion? = when (cloudAccount?.deleteAlone()) {
        null, CloudAccount.Deletion.NOT_SIGNED_IN -> null
        CloudAccount.Deletion.OFFLINE -> AccountDeletion(Res.string.account_delete_offline, signOut = false)
        CloudAccount.Deletion.FAILED -> AccountDeletion(Res.string.account_delete_failed, signOut = false)
        CloudAccount.Deletion.NEEDS_SIGN_IN -> AccountDeletion(Res.string.user_needs_to_autheticate, signOut = true)
        CloudAccount.Deletion.DELETED -> AccountDeletion(Res.string.user_deleted, signOut = true)
    }

    private companion object {
        const val LOG_TAIL_LINES = 2000
        const val KEY_PAUSE_MS = 600L
        val keyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}

private enum class SettingsConfirm { KEEP_NOTHING, CLEAR_LOG, LOGOUT, DELETE_ACCOUNT }

@Composable
fun SettingsDestination(
    snackbarHostState: SnackbarHostState,
    onLogin: () -> Unit,
    onSignedOut: () -> Unit,
    /** The category on screen; null = the list. */
    page: SettingsPage? = null,
    onOpenPage: (SettingsPage) -> Unit = {},
    onOpenNotifications: () -> Unit = {},
    /** Outlives this page: a deletion's outcome is told after the sign-out closed it. */
    shellScope: CoroutineScope = rememberCoroutineScope(),
) {
    val copy = rememberClipboard()
    val viewModel: SettingsViewModel = viewModel { SettingsViewModel() }
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf<SettingsConfirm?>(null) }
    fun snack(text: StringResource, long: Boolean = false) {
        scope.launch {
            snackbarHostState.showSnackbar(getString(text), duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }
    /** The outcome of work that goes on when the page is left: told wherever the user is by then. */
    fun finishAndTell(work: suspend () -> StringResource) {
        shellScope.launch { snackbarHostState.showSnackbar(getString(work()), duration = SnackbarDuration.Long) }
    }
    val exportDocument = rememberFileSaver("text/csv") { target ->
        if (target != null) scope.launch { viewModel.exportTo(target)?.let { snack(it) } } else viewModel.dropPendingExport()
    }
    val saveCopy = rememberFileSaver("application/octet-stream") { target ->
        shellScope.launch { viewModel.writeCopy(target)?.let { snackbarHostState.showSnackbar(getString(it), duration = SnackbarDuration.Long) } }
    }
    val pickCopy = rememberFilePicker { files ->
        files.firstOrNull()?.let { file -> scope.launch { viewModel.lookAtCopy(file)?.let { snack(it, long = true) } } }
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { }
    }
    fun logout() {
        cloudAccount?.signOut()
        CloudBackup.signedOut()
        onSignedOut()
    }

    LaunchedEffect(viewModel.cloudKeyNote) {
        viewModel.cloudKeyNote?.let {
            snack(it, long = true)
            viewModel.cloudKeyNoteShown()
        }
    }

    val keepsData by LocalData.states.collectAsState()
    fun export() {
        scope.launch {
            when (viewModel.exportReady()) {
                SettingsViewModel.ExportState.READY -> exportDocument(ExportFileNaming.suggestedName(LocalDateTime.now()))
                SettingsViewModel.ExportState.EMPTY -> snack(Res.string.export_not_ready)
                SettingsViewModel.ExportState.BUSY -> Unit
            }
        }
    }

    val cloudState by CloudBackup.states.collectAsState()
    val lastBackup by CloudBackup.lastBackups.collectAsState()
    SettingsScreen(
        page = page,
        onOpenPage = onOpenPage,
        onOpenNotifications = onOpenNotifications,
        keepLocal = viewModel.keepLocal,
        onKeepLocalChange = viewModel::changeKeepLocal,
        keepNothing = !keepsData,
        onKeepNothingChange = { on ->
            if (on) confirm = SettingsConfirm.KEEP_NOTHING
            else finishAndTell { viewModel.changeKeepNothing(false) }
        },
        deltaBasis30d = viewModel.deltaBasis30d,
        onDeltaBasis30dChange = viewModel::changeDeltaBasis30d,
        isSignedIn = viewModel.signedIn,
        cloudBackupNote = when (cloudState) {
            CloudBackup.State.CURRENT -> null
            CloudBackup.State.WAITING -> Res.string.cloud_backup_waiting
            CloudBackup.State.ASK -> Res.string.cloud_backup_ask
            CloudBackup.State.FAILED -> Res.string.cloud_backup_failed
            CloudBackup.State.TOO_LARGE -> Res.string.cloud_backup_too_large
        },
        onCloudBackupNote = { CoreService.saveToCloud() },
        lastCloudBackup = lastBackup.takeIf { it > 0 }?.let { DateFormats.dayTime(localDateTimeOf(it)) },
        coingeckoKey = viewModel.cgKey,
        coingeckoKeyStored = viewModel.cgKeyStored,
        onCoinGeckoKeyChange = viewModel::changeCgKey,
        cryptocompareKey = viewModel.ccKey,
        cryptocompareKeyStored = viewModel.ccKeyStored,
        onCryptoCompareKeyChange = viewModel::changeCcKey,
        cloudKeyModelOptions = listOf(
            stringResource(Res.string.cloud_key_model_device),
            stringResource(Res.string.cloud_key_model_password),
        ),
        cloudKeyModelSelected = viewModel.cloudKeyModelIndex,
        onCloudKeyModelSelected = viewModel::changeCloudKeyModel,
        cloudPasswordPending = viewModel.cloudPasswordPending,
        cloudPassword = viewModel.cloudPassword,
        onCloudPasswordChange = viewModel::changeCloudPassword,
        cloudPasswordApplyEnabled = viewModel.cloudPasswordApplyEnabled,
        onCloudPasswordApply = viewModel::applyCloudPassword,
        onDeletePriceCaches = {
            scope.launch { snack(if (viewModel.deletePriceCaches()) Res.string.caches_deleted else Res.string.caches_already_empty) }
        },
        onDeleteAllData = {
            finishAndTell { viewModel.deleteAllData() }
        },
        logVisible = viewModel.logVisible,
        onLogVisibleChange = viewModel::changeLogVisible,
        logFileLabels = listOf(stringResource(Res.string.log_file_app), stringResource(Res.string.log_file_core)),
        logFileSelected = viewModel.logFileIndex,
        onLogFileSelected = viewModel::changeLogFile,
        logFilterLabels = listOf(
            stringResource(Res.string.log_filter_all),
            stringResource(Res.string.log_filter_warning),
            stringResource(Res.string.log_filter_error),
        ),
        logFilterSelected = viewModel.logFilterIndex,
        onLogFilterSelected = viewModel::changeLogFilter,
        logLines = viewModel.logLines,
        onCopyLog = {
            val copied = viewModel.logText()?.let { copy("CDCsvParser log", it) } == true
            snack(if (copied) Res.string.log_copied else Res.string.log_copy_failed)
        },
        onClearLog = { confirm = SettingsConfirm.CLEAR_LOG },
        onExportData = ::export,
        // Without stored data there is nothing to copy, and nothing may be stored.
        fullCopy = if (passwordCipher != null && keepsData) FullCopyActions(viewModel::askNewCopy, pickCopy) else null,
        onLogin = onLogin,
        onLogout = { confirm = SettingsConfirm.LOGOUT },
        onDeleteAccount = { confirm = SettingsConfirm.DELETE_ACCOUNT },
        accountAvailable = cloudAccount != null,
        connectedSources = connectedSourcesPage,
    )

    when (val step = viewModel.copyStep) {
        null -> Unit
        SettingsViewModel.CopyStep.Working -> ProgressDialog()
        SettingsViewModel.CopyStep.AskNew -> FullCopySaveDialog(
            onSave = { password ->
                scope.launch {
                    val problem = viewModel.makeCopy(password)
                    if (problem != null) snack(problem, long = true) else saveCopy(ExportFileNaming.copyName(LocalDateTime.now()))
                }
            },
            onDismiss = viewModel::closeCopy,
        )
        is SettingsViewModel.CopyStep.AskOpen -> FullCopyOpenDialog(
            day = DateFormats.dayTime(localDateTimeOf(step.header.createdMs)),
            wrongPassword = step.wrongPassword,
            // The exchange goes on when the page is left.
            onOpen = { password ->
                shellScope.launch {
                    viewModel.openCopy(step.header, password)?.let { snackbarHostState.showSnackbar(getString(it), duration = SnackbarDuration.Long) }
                }
            },
            onDismiss = viewModel::closeCopy,
        )
    }

    if (confirm == SettingsConfirm.KEEP_NOTHING) {
        KeepNothingDialog(
            onExport = ::export,
            onConfirm = {
                confirm = null
                finishAndTell { viewModel.changeKeepNothing(true) }
            },
            onDismiss = { confirm = null },
        )
        return
    }
    confirm?.let { which ->
        val (title, message) = when (which) {
            SettingsConfirm.KEEP_NOTHING -> return
            SettingsConfirm.CLEAR_LOG -> Res.string.log_clear to Res.string.log_clear_question
            SettingsConfirm.LOGOUT -> Res.string.logout to Res.string.logoutQuestion
            SettingsConfirm.DELETE_ACCOUNT -> Res.string.delete_account to Res.string.deleteQuestion
        }
        ConfirmDialog(
            title = stringResource(title),
            text = stringResource(message),
            confirmLabel = stringResource(Res.string.yes),
            dismissLabel = stringResource(Res.string.no),
            onConfirm = {
                when (which) {
                    SettingsConfirm.KEEP_NOTHING -> Unit
                    SettingsConfirm.CLEAR_LOG -> scope.launch {
                        snack(viewModel.clearLog())
                    }
                    SettingsConfirm.LOGOUT -> logout()
                    SettingsConfirm.DELETE_ACCOUNT -> shellScope.launch {
                        val result = viewModel.deleteAccount() ?: return@launch
                        if (result.signOut) logout()
                        snackbarHostState.showSnackbar(getString(result.message), duration = SnackbarDuration.Long)
                    }
                }
            },
            onDismiss = { confirm = null },
        )
    }
}

/** The newest characters of the log a copy takes (a clip is one binder transaction). */
private const val MAX_CLIP_CHARS = 100_000
