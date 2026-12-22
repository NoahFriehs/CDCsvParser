package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.DataWipe
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStores
import at.msd.friehs_bicha.cdcsvparser.core.WipeEpoch
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.deleteAllData
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.logging.LogFilter
import at.msd.friehs_bicha.cdcsvparser.price.AssetLogos
import at.msd.friehs_bicha.cdcsvparser.price.CryptoPricesCryptoCompare
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.account_delete_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.account_delete_offline
import at.msd.friehs_bicha.cdcsvparser.shared.resources.all_data_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.caches_already_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.caches_deleted
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_key_model_device
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_key_model_password
import at.msd.friehs_bicha.cdcsvparser.shared.resources.core_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.deleteQuestion
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_not_ready
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_written
import at.msd.friehs_bicha.cdcsvparser.shared.resources.log_clear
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
import at.msd.friehs_bicha.cdcsvparser.ui.compose.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SettingsPage
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SettingsScreen
import at.msd.friehs_bicha.cdcsvparser.util.CloudMigration
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import at.msd.friehs_bicha.cdcsvparser.util.ExportFileNaming
import at.msd.friehs_bicha.cdcsvparser.util.ServicePrefs
import at.msd.friehs_bicha.cdcsvparser.util.StartupPrefs
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.now
import at.msd.friehs_bicha.cdcsvparser.util.toFile
import com.google.android.gms.tasks.Tasks
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.firestore
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

/**
 * Settings state: every toggle/field mirrors its DataStore value (written
 * through on change), plus the log viewer and the cloud-key handling. The
 * screen re-reads the stored values after a wipe so it never shows a
 * deleted value.
 */
class SettingsViewModel : ViewModel() {

    private val context: Context get() = App.instance

    var keepLocal by mutableStateOf(false); private set
    var deltaBasis30d by mutableStateOf(false); private set
    var signedIn by mutableStateOf(FirebaseAuth.getInstance().currentUser != null); private set
    var cgKey by mutableStateOf(""); private set
    var ccKey by mutableStateOf(""); private set
    var cloudKeyModelIndex by mutableIntStateOf(0); private set
    var cloudPassword by mutableStateOf(""); private set
    /** The password the cloud document is encrypted under (null = none stored). */
    private var cloudPasswordLastCommitted by mutableStateOf<String?>(null)
    /** A password change is being written to the cloud (Apply waits for it). */
    private var cloudPasswordApplying by mutableStateOf(false)
    val cloudPasswordApplyEnabled: Boolean
        get() = !cloudPasswordApplying && cloudPasswordLastCommitted != null && cloudPasswordLastCommitted != cloudPassword

    var logVisible by mutableStateOf(false); private set
    var logFileIndex by mutableIntStateOf(0); private set
    var logFilterIndex by mutableIntStateOf(0); private set
    var logLines by mutableStateOf<List<String>>(emptyList()); private set

    /** Re-encryptions run one at a time, off the main thread, and outlive the screen. */
    private val cloudReEncryptScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    init {
        readPreferences()
    }

    fun readPreferences() {
        // One switch for both stored flags; a state with only one of them on
        // (from the two-switch screen) counts as on and is completed.
        keepLocal = StartupPrefs.isDataLocal || StartupPrefs.fastStartEnabled
        if (keepLocal) changeKeepLocal(true)
        deltaBasis30d = UiPrefs.deltaBasis30d
        cgKey = ServicePrefs.coinGeckoApiKey
        ccKey = ServicePrefs.cryptoCompareApiKey
        cloudKeyModelIndex = if (ServicePrefs.cloudKeyModel == CoreCipher.KEY_MODEL_PASSWORD) 1 else 0
        val stored = ServicePrefs.cloudPassword
        cloudPassword = stored
        cloudPasswordLastCommitted = stored
    }

    fun onStart() {
        signedIn = FirebaseAuth.getInstance().currentUser != null
    }

    fun changeKeepLocal(value: Boolean) {
        keepLocal = value
        StartupPrefs.isDataLocal = value
        StartupPrefs.fastStartEnabled = value
    }
    fun changeDeltaBasis30d(value: Boolean) { deltaBasis30d = value; UiPrefs.deltaBasis30d = value }
    fun changeCgKey(key: String) { cgKey = key; ServicePrefs.coinGeckoApiKey = key }
    fun changeCcKey(key: String) { ccKey = key; ServicePrefs.cryptoCompareApiKey = key }

    /** A key-model switch re-encrypts the cloud document under the new model (old password as the read key). */
    fun changeCloudKeyModel(index: Int) {
        if (index == cloudKeyModelIndex) return
        val oldPassword = ServicePrefs.cloudPassword
        cloudKeyModelIndex = index
        ServicePrefs.cloudKeyModel = if (index == 1) CoreCipher.KEY_MODEL_PASSWORD else CoreCipher.KEY_MODEL_KEYSTORE
        cloudReEncryptScope.launch { CloudMigration.reEncryptUnderCurrentSettings(oldPassword) }
    }

    /** The typed password stays in the screen until Apply lands it: the stored one is the document's key. */
    fun changeCloudPassword(password: String) {
        cloudPassword = password
    }

    /**
     * Re-encrypts under the typed password (the committed one is the
     * read key) and stores it only once the cloud holds no document
     * under the old one; a failed run keeps the old password and Apply.
     */
    fun applyCloudPassword() {
        val committed = cloudPasswordLastCommitted ?: return
        val typed = cloudPassword
        if (committed == typed || cloudPasswordApplying) return
        cloudPasswordApplying = true
        cloudReEncryptScope.launch {
            val outcome = CloudMigration.reEncryptUnderCurrentSettings(committed, newPassword = typed)
            if (outcome.passwordLanded) {
                ServicePrefs.cloudPassword = typed
                cloudPasswordLastCommitted = typed
            }
            cloudPasswordApplying = false
        }
    }

    /** Deletes the on-disk price caches + the in-memory cache; true = something was deleted. */
    suspend fun deletePriceCaches(): Boolean = withContext(Dispatchers.IO) {
        // A fetch already on the network must not write the deleted caches back.
        WipeEpoch.bump()
        var deleted = 0
        for (name in DataWipe.PRICE_CACHE_FILE_NAMES) {
            val file = File(context.filesDir, name)
            if (file.exists() && file.delete()) deleted++
        }
        QuoteStores.clearAll()
        CryptoPricesCryptoCompare.forgetRejections()
        val hadLogos = File(context.filesDir, "logos").exists()
        AssetLogos.wipe()
        deleted > 0 || hadLogos
    }

    /** false = the core was busy (its step runs first: nothing was deleted). */
    suspend fun deleteAllData(): Boolean {
        coreOrBusy { CoreService.deleteAllData() } ?: return false
        readPreferences()
        return true
    }

    /**
     * True when the core has something to export. Checked before the
     * document picker opens: the picker creates the file on confirm, so a
     * later "nothing to export" would leave an empty file behind. The
     * export is kept for [exportTo], so the core serializes it once.
     */
    suspend fun exportReady(): Boolean {
        pendingExport = coreOrBusy { CoreService.csvExport() }
        return pendingExport != null
    }

    private var pendingExport: String? = null

    /** The picker was cancelled: the kept export is not needed. */
    fun dropPendingExport() { pendingExport = null }

    /** Writes the core's CSV export; the result string resource for the snackbar. */
    suspend fun exportTo(uri: Uri): StringResource {
        val csv = pendingExport.also { pendingExport = null }
            ?: coreOrBusy { CoreService.csvExport() }
            ?: return Res.string.export_not_ready
        return try {
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)
                    ?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                    ?: throw IOException("no output stream")
            }
            Res.string.export_written
        } catch (e: Exception) {
            FileLog.e("Settings-Export", "CSV export write failed: ${e.message}")
            Res.string.export_failed
        }
    }

    fun changeLogVisible(visible: Boolean) { logVisible = visible; refreshLog() }
    fun changeLogFile(index: Int) { logFileIndex = index; refreshLog() }
    fun changeLogFilter(index: Int) { logFilterIndex = index; refreshLog() }

    private fun logFile(fileIndex: Int): File =
        if (fileIndex == 0) FileLog.getLogFiles().toFile() else File(Core.logFilePath)

    private fun refreshLog() {
        if (!logVisible) return
        val fileIndex = logFileIndex
        val mode = LogFilter.Mode.values()[logFilterIndex]
        viewModelScope.launch {
            val lines = withContext(Dispatchers.IO) {
                val file = logFile(fileIndex)
                if (!file.exists() || !file.canRead()) emptyList() else file.readLines().takeLast(LOG_TAIL_LINES)
            }
            logLines = LogFilter.filter(lines, mode)
        }
    }

    /** Copies the shown log lines; false = nothing to copy. */
    /** Copies the shown log lines; false = nothing to copy or the system refused the clip. */
    fun copyLog(): Boolean {
        val lines = logLines
        if (lines.isEmpty()) return false
        // A clip travels through one binder transaction (~1 MB): keep the
        // newest part of a long log instead of failing silently.
        val text = lines.joinToString("\n").takeLast(MAX_CLIP_CHARS)
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("CDCsvParser log", text))
            true
        } catch (e: Exception) {
            FileLog.w("Settings", "Copying the log failed: $e")
            false
        }
    }

    suspend fun clearLog() {
        val fileIndex = logFileIndex
        withContext(Dispatchers.IO) {
            if (fileIndex == 0) {
                FileLog.clearLog()
            } else {
                val file = logFile(1)
                if (file.exists()) file.writeText("")
            }
        }
        logLines = emptyList()
    }

    /** What a delete-account run did: the snackbar text and whether to sign out. */
    data class AccountDeletion(val message: StringResource, val signOut: Boolean)

    /**
     * Deletes the cloud document, then the account: the document delete
     * needs the user's auth, and an account that cannot be deleted
     * (re-authentication needed) must not keep a document nobody can
     * reach. A retry after signing in again re-runs both (the document
     * delete is idempotent).
     */
    suspend fun deleteAccount(): AccountDeletion? = withContext(Dispatchers.IO) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            FileLog.e("Settings-DeleteUser", "deleteUser: user is null")
            return@withContext null
        }
        try {
            // Offline, Firestore acknowledges a delete only once it reached the server.
            Tasks.await(
                Firebase.firestore.collection("user").document(user.uid).delete(),
                ACCOUNT_DELETE_TIMEOUT_S,
                TimeUnit.SECONDS,
            )
            FileLog.d("Settings-DeleteUser", "User deleted from database.")
        } catch (e: TimeoutException) {
            FileLog.w("Settings-DeleteUser", "Document delete not acknowledged: offline")
            return@withContext AccountDeletion(Res.string.account_delete_offline, signOut = false)
        } catch (e: Exception) {
            FileLog.e("Settings-DeleteUser", "User could not be deleted from database: $e")
            return@withContext AccountDeletion(Res.string.account_delete_failed, signOut = false)
        }
        try {
            Tasks.await(user.delete(), ACCOUNT_DELETE_TIMEOUT_S, TimeUnit.SECONDS)
            FileLog.d("Settings-DeleteUser", "User account deleted.")
            AccountDeletion(Res.string.user_deleted, signOut = true)
        } catch (e: Exception) {
            FileLog.d("Settings-DeleteUser", e.toString())
            if (e.toString().contains("requires recent authentication")) {
                FileLog.d("Settings-DeleteUser", "User needs to reauthenticate.")
                AccountDeletion(Res.string.user_needs_to_autheticate, signOut = true)
            } else {
                AccountDeletion(Res.string.account_delete_failed, signOut = false)
            }
        }
    }

    private companion object {
        const val LOG_TAIL_LINES = 2000
        const val ACCOUNT_DELETE_TIMEOUT_S = 20L
    }
}

private enum class SettingsConfirm { CLEAR_LOG, LOGOUT, DELETE_ACCOUNT }

@Composable
fun SettingsDestination(
    snackbarHostState: SnackbarHostState,
    onLogin: () -> Unit,
    onSignedOut: () -> Unit,
    /** The category on screen; null = the list. */
    page: SettingsPage? = null,
    onOpenPage: (SettingsPage) -> Unit = {},
    onOpenNotifications: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel()
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf<SettingsConfirm?>(null) }
    fun snack(text: StringResource, long: Boolean = false) {
        scope.launch {
            snackbarHostState.showSnackbar(getString(text), duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
        }
    }
    val exportDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri != null) scope.launch { snack(viewModel.exportTo(uri)) } else viewModel.dropPendingExport()
    }
    LifecycleStartEffect(viewModel) {
        viewModel.onStart()
        onStopOrDispose { }
    }
    fun logout() {
        FirebaseAuth.getInstance().signOut()
        onSignedOut()
    }

    SettingsScreen(
        page = page,
        onOpenPage = onOpenPage,
        onOpenNotifications = onOpenNotifications,
        keepLocal = viewModel.keepLocal,
        onKeepLocalChange = viewModel::changeKeepLocal,
        deltaBasis30d = viewModel.deltaBasis30d,
        onDeltaBasis30dChange = viewModel::changeDeltaBasis30d,
        isSignedIn = viewModel.signedIn,
        coingeckoKey = viewModel.cgKey,
        onCoinGeckoKeyChange = viewModel::changeCgKey,
        cryptocompareKey = viewModel.ccKey,
        onCryptoCompareKeyChange = viewModel::changeCcKey,
        cloudKeyModelOptions = listOf(
            stringResource(Res.string.cloud_key_model_device),
            stringResource(Res.string.cloud_key_model_password),
        ),
        cloudKeyModelSelected = viewModel.cloudKeyModelIndex,
        onCloudKeyModelSelected = viewModel::changeCloudKeyModel,
        cloudPassword = viewModel.cloudPassword,
        onCloudPasswordChange = viewModel::changeCloudPassword,
        cloudPasswordApplyEnabled = viewModel.cloudPasswordApplyEnabled,
        onCloudPasswordApply = viewModel::applyCloudPassword,
        onDeletePriceCaches = {
            scope.launch { snack(if (viewModel.deletePriceCaches()) Res.string.caches_deleted else Res.string.caches_already_empty) }
        },
        onDeleteAllData = {
            scope.launch {
                // Busy = nothing was deleted: say so, the confirm promised a wipe.
                snack(if (viewModel.deleteAllData()) Res.string.all_data_deleted else Res.string.core_busy, long = true)
            }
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
        onCopyLog = { snack(if (viewModel.copyLog()) Res.string.log_copied else Res.string.log_copy_failed) },
        onClearLog = { confirm = SettingsConfirm.CLEAR_LOG },
        onExportData = {
            scope.launch {
                if (viewModel.exportReady()) {
                    exportDocument.launch(ExportFileNaming.suggestedName(LocalDateTime.now()))
                } else {
                    snack(Res.string.export_not_ready)
                }
            }
        },
        onLogin = onLogin,
        onLogout = { confirm = SettingsConfirm.LOGOUT },
        onDeleteAccount = { confirm = SettingsConfirm.DELETE_ACCOUNT },
        snackbarHostState = snackbarHostState,
    )

    confirm?.let { which ->
        val (title, message) = when (which) {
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
                    SettingsConfirm.CLEAR_LOG -> scope.launch {
                        viewModel.clearLog()
                        snack(Res.string.log_cleared)
                    }
                    SettingsConfirm.LOGOUT -> logout()
                    SettingsConfirm.DELETE_ACCOUNT -> scope.launch {
                        val result = viewModel.deleteAccount() ?: return@launch
                        snack(result.message, long = true)
                        if (result.signOut) logout()
                    }
                }
            },
            onDismiss = { confirm = null },
        )
    }
}

/** The newest characters of the log a copy takes (a clip is one binder transaction). */
private const val MAX_CLIP_CHARS = 100_000
