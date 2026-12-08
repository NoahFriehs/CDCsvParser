package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.nav.setPrivacy
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens

/**
 * Settings screen (Compose) in two tabs: General, Data & account. All
 * persistence (PreferenceHelper) + the Firebase confirm dialogs stay in the
 * destination.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    /** Keep the data on the device and open on it at the next start (one switch). */
    keepLocal: Boolean,
    onKeepLocalChange: (Boolean) -> Unit,
    /** The summary delta chip's basis: true = 30 days, false = 24 h. */
    deltaBasis30d: Boolean,
    onDeltaBasis30dChange: (Boolean) -> Unit,
    isSignedIn: Boolean,
    coingeckoKey: String,
    onCoinGeckoKeyChange: (String) -> Unit,
    cryptocompareKey: String,
    onCryptoCompareKeyChange: (String) -> Unit,
    cloudKeyModelOptions: List<String>,
    cloudKeyModelSelected: Int,
    onCloudKeyModelSelected: (Int) -> Unit,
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
    onAbout: () -> Unit,
    onLogin: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit,
    snackbarHostState: SnackbarHostState,
) {
    var showDeleteCachesDialog by remember { mutableStateOf(false) }
    var showProfiles by remember { mutableStateOf(false) }
    if (showProfiles) ImportProfilesSheet(onDismiss = { showProfiles = false })
    var showDeleteAllDataDialog by remember { mutableStateOf(false) }

    // Opens on General every time (the persistence UI tests toggle its
    // switches right after opening); kept across rotation.
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabLabels = listOf(
        stringResource(R.string.settings_tab_general),
        stringResource(R.string.settings_tab_data),
    )

    Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                tabLabels.forEachIndexed { index, label ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(label, textAlign = TextAlign.Center) },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.a11yTarget(),
                    )
                }
            }
            // Each tab scrolls on its own and opens at its top.
            val scroll = remember(selectedTab) { ScrollState(0) }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(16.dp),
            ) {
                when (selectedTab) {
                    0 -> {
                    SectionTitle(R.string.settings_startup, top = 0)
                    SwitchRow(
                        label = stringResource(R.string.keep_data_local),
                        checked = keepLocal,
                        enabled = true,
                        onCheckedChange = onKeepLocalChange,
                    )
                    SectionTitle(R.string.settings_display_privacy)
                    SwitchRow(
                        label = stringResource(R.string.summary_delta_basis_30d_title),
                        checked = deltaBasis30d,
                        enabled = true,
                        onCheckedChange = onDeltaBasis30dChange,
                    )
                    val appContext = LocalContext.current.applicationContext
                    SwitchRow(
                        label = stringResource(R.string.privacy_mode_title),
                        checked = Privacy.hidden,
                        enabled = true,
                        onCheckedChange = { setPrivacy(appContext, it) },
                    )
                    SwitchRow(
                        label = stringResource(R.string.secure_screens_title),
                        checked = SecureScreens.enabled,
                        enabled = true,
                        onCheckedChange = { on ->
                            SecureScreens.set(on)
                            PreferenceStore.saveInBackground { PreferenceHelper.setSecureScreens(appContext, on) }
                        },
                    )

                    Spacer(Modifier.height(24.dp))
                    DisplayCurrencySection()

                    Spacer(Modifier.height(24.dp))
                    LlmSettingsSection()

                    Spacer(Modifier.height(24.dp))

                    // Runtime price API keys.
                    Text(
                        text = stringResource(R.string.api_keys_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.api_keys_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    ApiKeyField(
                        label = stringResource(R.string.cg_key_label),
                        value = coingeckoKey,
                        onValueChange = onCoinGeckoKeyChange,
                        onClear = { onCoinGeckoKeyChange("") },
                    )
                    Spacer(Modifier.height(8.dp))
                    ApiKeyField(
                        label = stringResource(R.string.cc_key_label),
                        value = cryptocompareKey,
                        onValueChange = onCryptoCompareKeyChange,
                        onClear = { onCryptoCompareKeyChange("") },
                    )

                    Spacer(Modifier.height(24.dp))

                    // The two app logs (Kotlin app log + C++ core log).
                    // Read/filter/copy from the app itself - no adb needed; the
                    // crash entries show up here as ERROR lines.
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

                    Spacer(Modifier.height(24.dp))

                    FilledTonalButton(
                        onClick = onAbout,
                        modifier = Modifier.fillMaxWidth().a11yTarget(),
                    ) {
                        Text(stringResource(R.string.about_us))
                    }
                    }

                    else -> {
                    // Account first: the backup below needs it.
                    SectionTitle(R.string.settings_account)
                    if (isSignedIn) {
                        Text(
                            text = stringResource(R.string.settings_signed_in),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onLogout,
                            modifier = Modifier.fillMaxWidth().a11yTarget(),
                        ) { Text(stringResource(R.string.logout)) }
                    } else {
                        Text(
                            text = stringResource(R.string.settings_sign_in_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onLogin,
                            modifier = Modifier.fillMaxWidth().a11yTarget(),
                        ) { Text(stringResource(R.string.login)) }
                    }

                    // The cloud backup encryption: the key model + the switch.
                    // The password field exists only while the password model is selected.
                    SectionTitle(R.string.cloud_backup_section)
                    Text(
                        text = stringResource(R.string.cloud_backup_help),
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
                            label = stringResource(R.string.cloud_password_label),
                            value = cloudPassword,
                            onValueChange = onCloudPasswordChange,
                            onClear = { onCloudPasswordChange("") },
                        )
                        if (cloudPasswordApplyEnabled) {
                            TextButton(onClick = onCloudPasswordApply) {
                                Text(stringResource(R.string.cloud_password_apply))
                            }
                        }
                    }

                    // The data lifecycle: the CSV export (the copy the user
                    // keeps for a re-import) and the price-cache delete.
                    SectionTitle(R.string.delete_all_data_section)
                    SettingsAction(
                        title = stringResource(R.string.export_data),
                        supporting = stringResource(R.string.export_data_hint),
                        onClick = onExportData,
                    )
                    SettingsAction(
                        title = stringResource(R.string.profiles_title),
                        supporting = stringResource(R.string.profiles_hint),
                        onClick = { showProfiles = true },
                    )
                    SettingsAction(
                        title = stringResource(R.string.delete_price_caches),
                        supporting = stringResource(R.string.delete_price_caches_hint),
                        onClick = { showDeleteCachesDialog = true },
                    )

                    SectionTitle(R.string.sync_title)
                    ConnectedSourcesSection()

                    // Irreversible actions last, each behind a confirm dialog.
                    SectionTitle(R.string.settings_danger_zone, MaterialTheme.colorScheme.error)
                    SettingsAction(
                        title = stringResource(R.string.delete_all_data),
                        supporting = stringResource(R.string.delete_all_data_help),
                        onClick = { showDeleteAllDataDialog = true },
                        danger = true,
                    )
                    if (isSignedIn) {
                        SettingsAction(
                            title = stringResource(R.string.delete_account),
                            supporting = null,
                            onClick = onDeleteAccount,
                            danger = true,
                        )
                    }
                    }
                }
            }
        }
    }

    if (showDeleteCachesDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteCachesDialog = false },
            title = { Text(stringResource(R.string.delete_price_caches)) },
            text = { Text(stringResource(R.string.delete_price_caches_question)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteCachesDialog = false
                        onDeletePriceCaches()
                    },
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(R.string.yes)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteCachesDialog = false },
                    modifier = Modifier.a11yTarget(),
                ) {
                    Text(stringResource(R.string.no))
                }
            },
        )
    }

    if (showDeleteAllDataDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDataDialog = false },
            title = { Text(stringResource(R.string.delete_all_data)) },
            text = { Text(stringResource(R.string.delete_all_data_question)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteAllDataDialog = false
                        onDeleteAllData()
                    },
                    modifier = Modifier.a11yTarget(),
                ) { Text(stringResource(R.string.yes)) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteAllDataDialog = false },
                    modifier = Modifier.a11yTarget(),
                ) {
                    Text(stringResource(R.string.no))
                }
            },
        )
    }
}

@Composable
private fun SectionTitle(
    @StringRes text: Int,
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
