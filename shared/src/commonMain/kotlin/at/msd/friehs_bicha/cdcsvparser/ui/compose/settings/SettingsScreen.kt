package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import at.msd.friehs_bicha.cdcsvparser.core.cloudSignedIn
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data_cloud
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_price_caches
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_price_caches_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_account_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_auto_awesome_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_folder_open_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_sync_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_tune_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_visibility_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_display_privacy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_advanced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_sign_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_sign_in_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.yes
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.ConfirmDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.ImportProfilesSheet
import at.msd.friehs_bicha.cdcsvparser.ui.platform.isDebugBuild
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The settings categories, list order (Notifications is the alerts screen; "Delete all data" closes the list). */
enum class SettingsPage(val title: StringResource, val icon: DrawableResource) {
    ACCOUNT(Res.string.settings_account, Res.drawable.ic_account_24),
    DISPLAY(Res.string.settings_display_privacy, Res.drawable.ic_visibility_24),
    DATA(Res.string.settings_page_data, Res.drawable.ic_folder_open_24),
    SOURCES(Res.string.sync_title, Res.drawable.ic_sync_24),
    AI(Res.string.llm_title, Res.drawable.ic_auto_awesome_24),
    ADVANCED(Res.string.settings_page_advanced, Res.drawable.ic_tune_24),
}

/**
 * Settings (Compose): the category list, or one category's page - each
 * its own route. Short titles, the explanation as supporting text. All
 * persistence (PreferenceHelper) + the Firebase confirm dialogs stay in the
 * destination.
 */
@Composable
fun SettingsScreen(
    /** The page on screen; null = the category list. */
    page: SettingsPage?,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenNotifications: () -> Unit,
    /** Keep the data on the device and open on it at the next start (one switch). */
    keepLocal: Boolean,
    onKeepLocalChange: (Boolean) -> Unit,
    /** "Keep no data on this device": it rules out [keepLocal]. */
    keepNothing: Boolean,
    onKeepNothingChange: (Boolean) -> Unit,
    /** The summary delta chip's basis: true = 30 days, false = 24 h. */
    deltaBasis30d: Boolean,
    onDeltaBasis30dChange: (Boolean) -> Unit,
    isSignedIn: Boolean,
    /** Why the cloud backup is behind this device; null = it is not. */
    cloudBackupNote: StringResource? = null,
    onCloudBackupNote: () -> Unit = {},
    /** The day and time of this device's last cloud backup; null = not known. */
    lastCloudBackup: String? = null,
    coingeckoKey: String,
    /** false = the typed key could not be stored. */
    coingeckoKeyStored: Boolean = true,
    onCoinGeckoKeyChange: (String) -> Unit,
    cryptocompareKey: String,
    cryptocompareKeyStored: Boolean = true,
    onCryptoCompareKeyChange: (String) -> Unit,
    cloudKeyModelOptions: List<String>,
    cloudKeyModelSelected: Int,
    onCloudKeyModelSelected: (Int) -> Unit,
    /** "Password" is chosen but not applied yet. */
    cloudPasswordPending: Boolean,
    cloudPassword: String,
    onCloudPasswordChange: (String) -> Unit,
    cloudPasswordApplyEnabled: Boolean,
    onCloudPasswordApply: () -> Unit,
    onDeletePriceCaches: () -> Unit,
    onDeleteAllData: () -> Unit,
    logVisible: Boolean,
    onLogVisibleChange: (Boolean) -> Unit,
    logFileLabels: List<String>,
    logFileSelected: Int,
    onLogFileSelected: (Int) -> Unit,
    logFilterLabels: List<String>,
    logFilterSelected: Int,
    onLogFilterSelected: (Int) -> Unit,
    logLines: List<String>,
    onCopyLog: () -> Unit,
    onClearLog: () -> Unit,
    onExportData: () -> Unit,
    fullCopy: FullCopyActions? = null,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit,
    /** False hides the account category (no cloud backup on this platform). */
    accountAvailable: Boolean = true,
    /** The connected-sources page; null hides its category. */
    connectedSources: (@Composable () -> Unit)? = null,
) {
    var showDeleteCachesDialog by remember { mutableStateOf(false) }
    var showProfiles by remember { mutableStateOf(false) }
    if (showProfiles) ImportProfilesSheet(onDismiss = { showProfiles = false })
    var showDeleteAllDataDialog by remember { mutableStateOf(false) }

    // The activity root already pads for the system bars (and the cut-out); the shell shows the snackbars.
    Scaffold(contentWindowInsets = WindowInsets(0)) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pcVerticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            when (page) {
                null -> SettingsHome(
                    keepLocal = keepLocal,
                    keepNothing = keepNothing,
                    isSignedIn = isSignedIn,
                    accountAvailable = accountAvailable,
                    sourcesAvailable = connectedSources != null,
                    onOpenPage = onOpenPage,
                    onOpenNotifications = onOpenNotifications,
                    onDeleteAllData = { showDeleteAllDataDialog = true },
                )

                SettingsPage.ACCOUNT -> if (isSignedIn) {
                    SignedInAccount(
                        cloudBackupNote = cloudBackupNote,
                        onCloudBackupNote = onCloudBackupNote,
                        lastCloudBackup = lastCloudBackup,
                        cloudKeyModelOptions = cloudKeyModelOptions,
                        cloudKeyModelSelected = cloudKeyModelSelected,
                        onCloudKeyModelSelected = onCloudKeyModelSelected,
                        cloudPasswordPending = cloudPasswordPending,
                        cloudPassword = cloudPassword,
                        onCloudPasswordChange = onCloudPasswordChange,
                        cloudPasswordApplyEnabled = cloudPasswordApplyEnabled,
                        onCloudPasswordApply = onCloudPasswordApply,
                        onLogout = onLogout,
                        onDeleteAccount = onDeleteAccount,
                    )
                } else {
                    SettingsAction(
                        title = stringResource(Res.string.settings_sign_in),
                        supporting = stringResource(Res.string.settings_sign_in_hint),
                        onClick = onLogin,
                    )
                }

                SettingsPage.DISPLAY -> DisplayPage(deltaBasis30d, onDeltaBasis30dChange)

                SettingsPage.DATA -> DataPage(
                    keepLocal = keepLocal,
                    onKeepLocalChange = onKeepLocalChange,
                    keepNothing = keepNothing,
                    onKeepNothingChange = onKeepNothingChange,
                    onExportData = onExportData,
                    fullCopy = fullCopy,
                    onShowProfiles = { showProfiles = true },
                    onDeletePriceCaches = { showDeleteCachesDialog = true },
                )

                SettingsPage.SOURCES -> connectedSources?.invoke()

                SettingsPage.AI -> LlmSettingsSection()

                SettingsPage.ADVANCED -> {
                    PriceApiKeys(
                        coingeckoKey = coingeckoKey,
                        coingeckoKeyStored = coingeckoKeyStored,
                        onCoinGeckoKeyChange = onCoinGeckoKeyChange,
                        cryptocompareKey = cryptocompareKey,
                        cryptocompareKeyStored = cryptocompareKeyStored,
                        onCryptoCompareKeyChange = onCryptoCompareKeyChange,
                    )
                    Spacer(Modifier.height(24.dp))
                    // The two app logs (Kotlin app log + C++ core log), read
                    // from the app itself - no adb needed.
                    LogSection(
                        visible = logVisible,
                        onVisibleChange = onLogVisibleChange,
                        fileLabels = logFileLabels,
                        fileSelected = logFileSelected,
                        onFileSelected = onLogFileSelected,
                        filterLabels = logFilterLabels,
                        filterSelected = logFilterSelected,
                        onFilterSelected = onLogFilterSelected,
                        lines = logLines,
                        onCopy = onCopyLog,
                        onClear = onClearLog,
                    )
                    if (isDebugBuild) VerboseCoreLogSwitch()
                }
            }
        }
    }

    if (showDeleteCachesDialog) {
        ConfirmDialog(
            title = stringResource(Res.string.delete_price_caches),
            text = stringResource(Res.string.delete_price_caches_question),
            confirmLabel = stringResource(Res.string.yes),
            dismissLabel = stringResource(Res.string.no),
            onConfirm = onDeletePriceCaches,
            onDismiss = { showDeleteCachesDialog = false },
        )
    }

    if (showDeleteAllDataDialog) {
        ConfirmDialog(
            title = stringResource(Res.string.delete_all_data),
            text = stringResource(Res.string.delete_all_data_question) +
                if (cloudSignedIn()) "\n\n" + stringResource(Res.string.delete_all_data_cloud) else "",
            confirmLabel = stringResource(Res.string.yes),
            dismissLabel = stringResource(Res.string.no),
            onConfirm = onDeleteAllData,
            onDismiss = { showDeleteAllDataDialog = false },
        )
    }
}
