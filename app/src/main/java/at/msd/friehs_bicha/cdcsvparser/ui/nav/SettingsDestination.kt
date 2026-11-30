package at.msd.friehs_bicha.cdcsvparser.ui.nav

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import at.msd.friehs_bicha.cdcsvparser.App
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AppType
import at.msd.friehs_bicha.cdcsvparser.util.ExportFileNaming
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.DataWipe
import at.msd.friehs_bicha.cdcsvparser.core.QuoteStores
import at.msd.friehs_bicha.cdcsvparser.logging.FileLog
import at.msd.friehs_bicha.cdcsvparser.logging.LogFilter
import at.msd.friehs_bicha.cdcsvparser.ui.compose.SettingsScreen
import at.msd.friehs_bicha.cdcsvparser.util.CloudMigration
import at.msd.friehs_bicha.cdcsvparser.util.CoreCipher
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.firestore
import com.google.firebase.Firebase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDateTime

/**
 * Settings state: every toggle/field mirrors its DataStore value (written
 * through on change), plus the log viewer and the cloud-key handling. The
 * screen re-reads the stored values after a wipe so it never shows a
 * deleted value.
 */
class SettingsViewModel : ViewModel() {

    private val context: Context get() = App.instance

    var appTypeIndex by mutableIntStateOf(0); private set
    var useStrictType by mutableStateOf(false); private set
    var dataLocal by mutableStateOf(false); private set
    var fastStart by mutableStateOf(false); private set
    var deltaBasis30d by mutableStateOf(false); private set
    var signedIn by mutableStateOf(FirebaseAuth.getInstance().currentUser != null); private set
    var cgKey by mutableStateOf(""); private set
    var ccKey by mutableStateOf(""); private set
    var cloudKeyModelIndex by mutableIntStateOf(0); private set
    var cloudPassword by mutableStateOf(""); private set
    /** The password the cloud document is encrypted under (null = none stored). */
    private var cloudPasswordLastCommitted by mutableStateOf<String?>(null)
    val cloudPasswordApplyEnabled: Boolean
        get() = cloudPasswordLastCommitted != null && cloudPasswordLastCommitted != cloudPassword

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
        appTypeIndex = PreferenceHelper.getSelectedType(context).ordinal
        useStrictType = PreferenceHelper.getUseStrictType(context)
        dataLocal = PreferenceHelper.getIsDataLocal(context)
        fastStart = PreferenceHelper.getFastStartEnabled(context)
        deltaBasis30d = PreferenceHelper.getDeltaBasis30d(context)
        cgKey = PreferenceHelper.getCoinGeckoApiKey(context)
        ccKey = PreferenceHelper.getCryptoCompareApiKey(context)
        cloudKeyModelIndex = if (PreferenceHelper.getCloudKeyModel(context) == CoreCipher.KEY_MODEL_PASSWORD) 1 else 0
        val stored = PreferenceHelper.getCloudPassword(context)
        cloudPassword = stored
        cloudPasswordLastCommitted = stored
    }

    fun onStart() {
        signedIn = FirebaseAuth.getInstance().currentUser != null
    }

    fun changeAppType(index: Int) {
        appTypeIndex = index
        PreferenceHelper.setSelectedType(context, AppType.values()[index])
    }
    fun changeStrictType(value: Boolean) { useStrictType = value; PreferenceHelper.setUseStrictType(context, value) }
    fun changeDataLocal(value: Boolean) { dataLocal = value; PreferenceHelper.setIsDataLocal(context, value) }
    fun changeFastStart(value: Boolean) { fastStart = value; PreferenceHelper.setFastStartEnabled(context, value) }
    fun changeDeltaBasis30d(value: Boolean) { deltaBasis30d = value; PreferenceHelper.setDeltaBasis30d(context, value) }
    fun changeCgKey(key: String) { cgKey = key; PreferenceHelper.setCoinGeckoApiKey(context, key) }
    fun changeCcKey(key: String) { ccKey = key; PreferenceHelper.setCryptoCompareApiKey(context, key) }

    /** A key-model switch re-encrypts the cloud document under the new model (old password as the read key). */
    fun changeCloudKeyModel(index: Int) {
        if (index == cloudKeyModelIndex) return
        val oldPassword = PreferenceHelper.getCloudPassword(context)
        cloudKeyModelIndex = index
        PreferenceHelper.setCloudKeyModel(
            context,
            if (index == 1) CoreCipher.KEY_MODEL_PASSWORD else CoreCipher.KEY_MODEL_KEYSTORE,
        )
        cloudReEncryptScope.launch { CloudMigration.reEncryptUnderCurrentSettings(oldPassword) }
    }

    fun changeCloudPassword(password: String) {
        cloudPassword = password
        PreferenceHelper.setCloudPassword(context, password)
    }

    /** Re-encrypts under the edited password; the committed one is the read key. */
    fun applyCloudPassword() {
        val committed = cloudPasswordLastCommitted
        val current = cloudPassword
        if (committed != null && committed != current) {
            cloudReEncryptScope.launch { CloudMigration.reEncryptUnderCurrentSettings(committed) }
            cloudPasswordLastCommitted = current
        }
    }

    /** Deletes the on-disk price caches + the in-memory cache; true = something was deleted. */
    suspend fun deletePriceCaches(): Boolean = withContext(Dispatchers.IO) {
        var deleted = 0
        for (name in DataWipe.PRICE_CACHE_FILE_NAMES) {
            val file = File(context.filesDir, name)
            if (file.exists() && file.delete()) deleted++
        }
        QuoteStores.clearAll()
        deleted > 0
    }

    suspend fun deleteAllData() {
        withContext(Dispatchers.IO) { CoreService.deleteAllData() }
        readPreferences()
    }

    /**
     * True when the core has something to export. Checked before the
     * document picker opens: the picker creates the file on confirm, so a
     * later "nothing to export" would leave an empty file behind. The
     * export is kept for [exportTo], so the core serializes it once.
     */
    suspend fun exportReady(): Boolean {
        pendingExport = withContext(Dispatchers.IO) { CoreService.csvExport() }
        return pendingExport != null
    }

    private var pendingExport: String? = null

    /** The picker was cancelled: the kept export is not needed. */
    fun dropPendingExport() { pendingExport = null }

    /** Writes the core's CSV export; the result string resource for the snackbar. */
    suspend fun exportTo(uri: Uri): Int {
        val csv = pendingExport.also { pendingExport = null }
            ?: withContext(Dispatchers.IO) { CoreService.csvExport() }
            ?: return R.string.export_not_ready
        return try {
            withContext(Dispatchers.IO) {
                context.contentResolver.openOutputStream(uri)
                    ?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                    ?: throw IOException("no output stream")
            }
            R.string.export_written
        } catch (e: Exception) {
            FileLog.e("Settings-Export", "CSV export write failed: ${e.message}")
            R.string.export_failed
        }
    }

    fun changeLogVisible(visible: Boolean) { logVisible = visible; refreshLog() }
    fun changeLogFile(index: Int) { logFileIndex = index; refreshLog() }
    fun changeLogFilter(index: Int) { logFilterIndex = index; refreshLog() }

    private fun logFile(fileIndex: Int): File =
        if (fileIndex == 0) FileLog.getLogFiles() else File(Core.logFilePath)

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
    fun copyLog(): Boolean {
        val lines = logLines
        if (lines.isEmpty()) return false
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("CDCsvParser log", lines.joinToString("\n")))
        return true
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

    /** Deletes the cloud document + the account; the snackbar resource of the outcome. */
    fun deleteAccount(onResult: (Int?) -> Unit) {
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null) {
            FileLog.e("Settings-DeleteUser", "deleteUser: user is null")
            return
        }
        Firebase.firestore.collection("user").document(user.uid).delete().addOnCompleteListener {
            if (it.isSuccessful) FileLog.d("Settings-DeleteUser", "User deleted from database.")
            else FileLog.e("Settings-DeleteUser", "User could not be deleted from database: ${it.exception}")
        }
        user.delete().addOnCompleteListener { task ->
            if (task.isSuccessful) {
                FileLog.d("Settings-DeleteUser", "User account deleted.")
                onResult(R.string.user_deleted)
            } else {
                val exception = task.exception
                if (exception != null) FileLog.d("Settings-DeleteUser", exception.toString())
                if (exception?.toString()?.contains("requires recent authentication") == true) {
                    FileLog.d("Settings-DeleteUser", "User needs to reauthenticate.")
                    onResult(R.string.user_needs_to_autheticate)
                } else {
                    onResult(null)
                }
            }
        }
    }

    private companion object {
        const val LOG_TAIL_LINES = 2000
    }
}

private enum class SettingsConfirm { CLEAR_LOG, LOGOUT, DELETE_ACCOUNT }

@Composable
fun SettingsDestination(
    snackbarHostState: SnackbarHostState,
    onAbout: () -> Unit,
    onLogin: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val viewModel: SettingsViewModel = viewModel()
    val scope = rememberCoroutineScope()
    var confirm by rememberSaveable { mutableStateOf<SettingsConfirm?>(null) }
    fun snack(resId: Int, long: Boolean = false) {
        val text = resources.getString(resId)
        scope.launch {
            snackbarHostState.showSnackbar(text, duration = if (long) SnackbarDuration.Long else SnackbarDuration.Short)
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
        appTypeOptions = stringArrayResource(R.array.appTypes).toList(),
        appTypeSelected = viewModel.appTypeIndex,
        onAppTypeSelected = viewModel::changeAppType,
        useStrictType = viewModel.useStrictType,
        strictTypeEnabled = viewModel.appTypeIndex != AppType.CroCard.ordinal,
        onUseStrictTypeChange = viewModel::changeStrictType,
        dataLocal = viewModel.dataLocal,
        onDataLocalChange = viewModel::changeDataLocal,
        fastStart = viewModel.fastStart,
        fastStartEnabled = viewModel.dataLocal,
        onFastStartChange = viewModel::changeFastStart,
        deltaBasis30d = viewModel.deltaBasis30d,
        onDeltaBasis30dChange = viewModel::changeDeltaBasis30d,
        isSignedIn = viewModel.signedIn,
        coingeckoKey = viewModel.cgKey,
        onCoinGeckoKeyChange = viewModel::changeCgKey,
        cryptocompareKey = viewModel.ccKey,
        onCryptoCompareKeyChange = viewModel::changeCcKey,
        cloudKeyModelOptions = listOf(
            stringResource(R.string.cloud_key_model_device),
            stringResource(R.string.cloud_key_model_password),
        ),
        cloudKeyModelSelected = viewModel.cloudKeyModelIndex,
        onCloudKeyModelSelected = viewModel::changeCloudKeyModel,
        cloudPassword = viewModel.cloudPassword,
        onCloudPasswordChange = viewModel::changeCloudPassword,
        cloudPasswordApplyEnabled = viewModel.cloudPasswordApplyEnabled,
        onCloudPasswordApply = viewModel::applyCloudPassword,
        onDeletePriceCaches = {
            scope.launch { snack(if (viewModel.deletePriceCaches()) R.string.caches_deleted else R.string.caches_already_empty) }
        },
        onDeleteAllData = {
            scope.launch {
                viewModel.deleteAllData()
                snack(R.string.all_data_deleted)
            }
        },
        logVisible = viewModel.logVisible,
        onLogVisibleChange = viewModel::changeLogVisible,
        logFileLabels = listOf(stringResource(R.string.log_file_app), stringResource(R.string.log_file_core)),
        logFileSelected = viewModel.logFileIndex,
        onLogFileSelected = viewModel::changeLogFile,
        logFilterLabels = listOf(
            stringResource(R.string.log_filter_all),
            stringResource(R.string.log_filter_warning),
            stringResource(R.string.log_filter_error),
        ),
        logFilterSelected = viewModel.logFilterIndex,
        onLogFilterSelected = viewModel::changeLogFilter,
        logLines = viewModel.logLines,
        onCopyLog = { if (viewModel.copyLog()) snack(R.string.log_copied) },
        onClearLog = { confirm = SettingsConfirm.CLEAR_LOG },
        onExportData = {
            scope.launch {
                if (viewModel.exportReady()) {
                    exportDocument.launch(ExportFileNaming.suggestedName(LocalDateTime.now()))
                } else {
                    snack(R.string.export_not_ready)
                }
            }
        },
        onAbout = onAbout,
        onLogin = onLogin,
        onLogout = { confirm = SettingsConfirm.LOGOUT },
        onDeleteAccount = { confirm = SettingsConfirm.DELETE_ACCOUNT },
        snackbarHostState = snackbarHostState,
    )

    confirm?.let { which ->
        val (title, message) = when (which) {
            SettingsConfirm.CLEAR_LOG -> R.string.log_clear to R.string.log_clear_question
            SettingsConfirm.LOGOUT -> R.string.logout to R.string.logoutQuestion
            SettingsConfirm.DELETE_ACCOUNT -> R.string.delete_account to R.string.deleteQuestion
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(message)) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    when (which) {
                        SettingsConfirm.CLEAR_LOG -> scope.launch {
                            viewModel.clearLog()
                            snack(R.string.log_cleared)
                        }
                        SettingsConfirm.LOGOUT -> logout()
                        SettingsConfirm.DELETE_ACCOUNT -> {
                            viewModel.deleteAccount { res -> if (res != null) snack(res, long = true) }
                            logout()
                        }
                    }
                }) { Text(stringResource(R.string.yes)) }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.no)) }
            },
        )
    }
}
