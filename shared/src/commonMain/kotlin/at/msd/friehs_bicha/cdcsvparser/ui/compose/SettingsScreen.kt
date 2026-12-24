package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.core.cloudSignedIn
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data_cloud
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_keep_nothing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_blocks_start
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.api_keys_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.api_keys_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cc_key_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cg_key_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_behind
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_apply
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_pending
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_price_caches
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_price_caches_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_price_caches_question
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_data_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_account_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_auto_awesome_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_folder_open_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_notifications_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_sync_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_tune_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_visibility_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_data_local
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_data_local_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.llm_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.logout
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_alerts_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_mode_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_mode_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.secure_screens_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.secure_screens_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_display_privacy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_advanced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_notifications
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_sign_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_sign_in_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_signed_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_advanced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_ai
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_keep_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_keep_on
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_privacy_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_privacy_on
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_signed_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_signed_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_sources
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_basis_30d_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_basis_30d_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sync_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.yes
import at.msd.friehs_bicha.cdcsvparser.ui.nav.setPrivacy
import at.msd.friehs_bicha.cdcsvparser.ui.platform.isDebugBuild
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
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
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit,
    snackbarHostState: SnackbarHostState,
    /** False hides the account category (no cloud backup on this platform). */
    accountAvailable: Boolean = true,
    /** The connected-sources page; null hides its category. */
    connectedSources: (@Composable () -> Unit)? = null,
) {
    var showDeleteCachesDialog by remember { mutableStateOf(false) }
    var showProfiles by remember { mutableStateOf(false) }
    if (showProfiles) ImportProfilesSheet(onDismiss = { showProfiles = false })
    var showDeleteAllDataDialog by remember { mutableStateOf(false) }

    // The activity root already pads for the system bars (and the cut-out).
    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }, contentWindowInsets = WindowInsets(0)) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            when (page) {
                null -> {
                    val display by DisplayCurrency.state.collectAsState()
                    val summaries = mapOf(
                        SettingsPage.ACCOUNT to stringResource(
                            if (isSignedIn) Res.string.settings_summary_signed_in else Res.string.settings_summary_signed_out,
                        ),
                        SettingsPage.DISPLAY to stringResource(
                            if (Privacy.hidden) Res.string.settings_summary_privacy_on else Res.string.settings_summary_privacy_off,
                        ) + " · " + display.code,
                        SettingsPage.DATA to stringResource(
                            when {
                                keepNothing -> Res.string.settings_summary_keep_nothing
                                keepLocal -> Res.string.settings_summary_keep_on
                                else -> Res.string.settings_summary_keep_off
                            },
                        ),
                        SettingsPage.SOURCES to stringResource(Res.string.settings_summary_sources),
                        SettingsPage.AI to stringResource(Res.string.settings_summary_ai),
                        SettingsPage.ADVANCED to stringResource(Res.string.settings_summary_advanced),
                    )
                    SettingsPage.entries.forEach { entry ->
                        val shown = when (entry) {
                            SettingsPage.ACCOUNT -> accountAvailable
                            SettingsPage.SOURCES -> connectedSources != null
                            else -> true
                        }
                        if (shown) {
                            CategoryRow(entry.icon, stringResource(entry.title), summaries.getValue(entry)) { onOpenPage(entry) }
                        }
                        if (entry == SettingsPage.SOURCES) {
                            CategoryRow(
                                Res.drawable.ic_notifications_24,
                                stringResource(Res.string.settings_page_notifications),
                                stringResource(Res.string.more_alerts_hint),
                                onOpenNotifications,
                            )
                        }
                    }
                    // Irreversible, behind a confirm dialog.
                    SettingsAction(
                        title = stringResource(Res.string.delete_all_data),
                        supporting = stringResource(Res.string.delete_all_data_help),
                        onClick = { showDeleteAllDataDialog = true },
                        danger = true,
                    )
                }

                SettingsPage.ACCOUNT -> {
                    if (isSignedIn) {
                        Text(
                            text = stringResource(Res.string.settings_signed_in),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        cloudBackupNote?.let {
                            SettingsAction(
                                title = stringResource(Res.string.cloud_backup_behind),
                                supporting = stringResource(it),
                                onClick = onCloudBackupNote,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onLogout,
                            modifier = Modifier.fillMaxWidth().a11yTarget(),
                        ) { Text(stringResource(Res.string.logout)) }

                        // The cloud backup encryption (signed in only): the key
                        // model; the password field exists only while the
                        // password model is selected.
                        SectionTitle(Res.string.cloud_backup_section)
                        Text(
                            text = stringResource(Res.string.cloud_backup_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            cloudKeyModelOptions.forEachIndexed { index, label ->
                                SegmentedButton(
                                    selected = index == cloudKeyModelSelected,
                                    onClick = { onCloudKeyModelSelected(index) },
                                    shape = SegmentedButtonDefaults.itemShape(index, cloudKeyModelOptions.size),
                                    modifier = Modifier.a11yTarget(),
                                ) { Text(label) }
                            }
                        }
                        if (cloudKeyModelSelected == 1) {
                            Spacer(Modifier.height(8.dp))
                            ApiKeyField(
                                label = stringResource(Res.string.cloud_password_label),
                                value = cloudPassword,
                                onValueChange = onCloudPasswordChange,
                                onClear = { onCloudPasswordChange("") },
                            )
                            if (cloudPasswordPending) {
                                Text(
                                    text = stringResource(Res.string.cloud_password_pending),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (cloudPasswordApplyEnabled) {
                                TextButton(onClick = onCloudPasswordApply) {
                                    Text(stringResource(Res.string.cloud_password_apply))
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        SettingsAction(
                            title = stringResource(Res.string.delete_account),
                            supporting = null,
                            onClick = onDeleteAccount,
                            danger = true,
                        )
                    } else {
                        SettingsAction(
                            title = stringResource(Res.string.settings_sign_in),
                            supporting = stringResource(Res.string.settings_sign_in_hint),
                            onClick = onLogin,
                        )
                    }
                }

                SettingsPage.DISPLAY -> {
                    SwitchRow(
                        label = stringResource(Res.string.privacy_mode_title),
                        supporting = stringResource(Res.string.privacy_mode_hint),
                        checked = Privacy.hidden,
                        enabled = true,
                        onCheckedChange = { setPrivacy(it) },
                    )
                    SwitchRow(
                        label = stringResource(Res.string.secure_screens_title),
                        supporting = stringResource(Res.string.secure_screens_hint),
                        checked = SecureScreens.enabled,
                        enabled = true,
                        onCheckedChange = { on ->
                            SecureScreens.set(on)
                            PreferenceStore.saveInBackground { UiPrefs.secureScreens = on }
                        },
                    )
                    SwitchRow(
                        label = stringResource(Res.string.summary_delta_basis_30d_title),
                        supporting = stringResource(Res.string.summary_delta_basis_30d_hint),
                        checked = deltaBasis30d,
                        enabled = true,
                        onCheckedChange = onDeltaBasis30dChange,
                    )
                    Spacer(Modifier.height(16.dp))
                    DisplayCurrencySection()
                }

                SettingsPage.DATA -> {
                    SwitchRow(
                        label = stringResource(Res.string.keep_data_local),
                        supporting = stringResource(
                            if (keepNothing) Res.string.keep_nothing_blocks_start else Res.string.keep_data_local_hint,
                        ),
                        checked = keepLocal && !keepNothing,
                        enabled = !keepNothing,
                        onCheckedChange = onKeepLocalChange,
                    )
                    SwitchRow(
                        label = stringResource(Res.string.keep_nothing),
                        supporting = stringResource(Res.string.keep_nothing_hint),
                        checked = keepNothing,
                        enabled = true,
                        onCheckedChange = onKeepNothingChange,
                    )
                    Spacer(Modifier.height(8.dp))
                    SettingsAction(
                        title = stringResource(Res.string.export_data),
                        supporting = stringResource(Res.string.export_data_hint),
                        onClick = onExportData,
                    )
                    SettingsAction(
                        title = stringResource(Res.string.profiles_title),
                        supporting = stringResource(Res.string.profiles_hint),
                        onClick = { showProfiles = true },
                    )
                    SettingsAction(
                        title = stringResource(Res.string.delete_price_caches),
                        supporting = stringResource(Res.string.delete_price_caches_hint),
                        onClick = { showDeleteCachesDialog = true },
                    )
                }

                SettingsPage.SOURCES -> connectedSources?.invoke()

                SettingsPage.AI -> LlmSettingsSection()

                SettingsPage.ADVANCED -> {
                    // Runtime price API keys.
                    Text(
                        text = stringResource(Res.string.api_keys_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(Res.string.api_keys_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    ApiKeyField(
                        label = stringResource(Res.string.cg_key_label),
                        value = coingeckoKey,
                        onValueChange = onCoinGeckoKeyChange,
                        onClear = { onCoinGeckoKeyChange("") },
                        stored = coingeckoKeyStored,
                    )
                    Spacer(Modifier.height(8.dp))
                    ApiKeyField(
                        label = stringResource(Res.string.cc_key_label),
                        value = cryptocompareKey,
                        onValueChange = onCryptoCompareKeyChange,
                        onClear = { onCryptoCompareKeyChange("") },
                        stored = cryptocompareKeyStored,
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

@Composable
private fun SectionTitle(
    text: StringResource,
    color: Color = MaterialTheme.colorScheme.primary,
    top: Int = 24,
) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = color,
        modifier = Modifier.padding(top = top.dp, bottom = 8.dp),
    )
}

/** One category of the settings list: icon, title, the current state in one line, a chevron. */
@Composable
private fun CategoryRow(icon: DrawableResource, title: String, summary: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick).a11yTarget(),
    )
}

/** One tappable settings line: a title, an optional explanation; error-toned when [danger]. */
@Composable
private fun SettingsAction(title: String, supporting: String?, onClick: () -> Unit, danger: Boolean = false) {
    // The screen's column is already inset: a plain clickable block, not a padded ListItem.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .a11yTarget()
            .padding(vertical = 10.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        supporting?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
