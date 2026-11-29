package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.ScrollState
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.style.TextAlign
import at.msd.friehs_bicha.cdcsvparser.R

/**
 * Settings screen (Compose) in four tabs: General, Portfolio, Alerts,
 * Data & account. All persistence (PreferenceHelper) + the Firebase confirm
 * dialogs stay in the destination.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    appTypeOptions: List<String>,
    appTypeSelected: Int,
    onAppTypeSelected: (Int) -> Unit,
    useStrictType: Boolean,
    strictTypeEnabled: Boolean,
    onUseStrictTypeChange: (Boolean) -> Unit,
    dataLocal: Boolean,
    onDataLocalChange: (Boolean) -> Unit,
    fastStart: Boolean,
    fastStartEnabled: Boolean,
    onFastStartChange: (Boolean) -> Unit,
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
    var appTypeExpanded by remember { mutableStateOf(false) }
    var showDeleteCachesDialog by remember { mutableStateOf(false) }
    var showDeleteAllDataDialog by remember { mutableStateOf(false) }

    // Opens on General every time (the persistence UI tests toggle its
    // switches right after opening); kept across rotation.
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val tabLabels = listOf(
        stringResource(R.string.settings_tab_general),
        stringResource(R.string.settings_tab_portfolio),
        stringResource(R.string.settings_tab_alerts),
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
                    ExposedDropdownMenuBox(
                        expanded = appTypeExpanded,
                        onExpandedChange = { appTypeExpanded = it },
                    ) {
                        TextField(
                            value = appTypeOptions.getOrElse(appTypeSelected) { "" },
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.app_type_label)) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(appTypeExpanded) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = appTypeExpanded,
                            onDismissRequest = { appTypeExpanded = false },
                        ) {
                            appTypeOptions.forEachIndexed { index, label ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        onAppTypeSelected(index)
                                        appTypeExpanded = false
                                    },
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(24.dp))

                    SwitchRow(
                        label = stringResource(R.string.use_strict_wallet_type),
                        checked = useStrictType,
                        enabled = strictTypeEnabled,
                        onCheckedChange = onUseStrictTypeChange,
                    )
                    SwitchRow(
                        label = stringResource(R.string.store_data_local_needed_for_faststart),
                        checked = dataLocal,
                        enabled = true,
                        onCheckedChange = onDataLocalChange,
                    )
                    SwitchRow(
                        label = stringResource(R.string.enable_faststart),
                        checked = fastStart,
                        enabled = fastStartEnabled,
                        onCheckedChange = onFastStartChange,
                    )
                    SwitchRow(
                        label = stringResource(R.string.summary_delta_basis_30d_title),
                        checked = deltaBasis30d,
                        enabled = true,
                        onCheckedChange = onDeltaBasis30dChange,
                    )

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

                    1 -> {
                    // The user-owned balance sheet (liabilities): the core owns
                    // the state, the math and the persistence; the section owns
                    // its own UI state (the core's sheetList lines).
                    SettingsLiabilitiesSection()

                    Spacer(Modifier.height(24.dp))

                    // The user-owned balance sheet (non-financial assets): the
                    // same core section, the declared values are static (no
                    // schedule math) with the last-updated stamp as the honesty
                    // signal.
                    SettingsAssetsSection()

                    Spacer(Modifier.height(24.dp))

                    // The user-owned balance sheet (financial goals): the same
                    // core section; the progress is core-computed on the net
                    // worth snapshot (the two core metrics, never app-side math).
                    SettingsGoalsSection()

                    Spacer(Modifier.height(24.dp))

                    // Stock / ETF holdings: the same core sheet, valued
                    // from the live quotes the app pushes.
                    SettingsStocksSection()
                    }

                    2 -> {
                    // The price & goal alerts: the CORE owns the state, the
                    // crossing math and the persistence (evaluated on the
                    // worker's price pass); the section owns its CRUD, the
                    // notification permission and the delivery.
                    SettingsAlertsSection()
                    }

                    else -> {
                    // The cloud backup encryption: the key model in force + the
                    // model switch. The password field exists only while the
                    // password model is selected.
                    Text(
                        text = stringResource(R.string.cloud_backup_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.cloud_backup_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(
                            if (cloudKeyModelSelected == 1) {
                                R.string.cloud_state_password
                            } else {
                                R.string.cloud_state_keystore
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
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

                    Spacer(Modifier.height(24.dp))

                    // The data lifecycle: the CSV export (the copy the user keeps for
                    // the re-import), the price-cache delete and the full wipe (the
                    // in-app data-deletion entry point - one confirm dialog, the
                    // localized wording states what goes and how to get it back).
                    Text(
                        text = stringResource(R.string.delete_all_data_section),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    // Data export: the core's own serializer builds the whole
                    // file, the SAF picker (in the destination) picks the target -
                    // the app keeps no copy.
                    OutlinedButton(
                        onClick = onExportData,
                        modifier = Modifier.fillMaxWidth().a11yTarget(),
                    ) {
                        Text(stringResource(R.string.export_data))
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showDeleteCachesDialog = true },
                        modifier = Modifier.fillMaxWidth().a11yTarget(),
                    ) {
                        Text(stringResource(R.string.delete_price_caches))
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.delete_all_data_help),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showDeleteAllDataDialog = true },
                        modifier = Modifier.fillMaxWidth().a11yTarget(),
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Text(stringResource(R.string.delete_all_data))
                    }

                    Spacer(Modifier.height(24.dp))

                    if (isSignedIn) {
                        OutlinedButton(
                            onClick = onLogout,
                            modifier = Modifier.fillMaxWidth().a11yTarget(),
                        ) { Text(stringResource(R.string.logout)) }
                        Spacer(Modifier.height(8.dp))
                        Button(
                            onClick = onDeleteAccount,
                            modifier = Modifier.fillMaxWidth().a11yTarget(),
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError,
                            ),
                        ) { Text(stringResource(R.string.delete_account)) }
                    } else {
                        OutlinedButton(
                            onClick = onLogin,
                            modifier = Modifier.fillMaxWidth().a11yTarget(),
                        ) { Text(stringResource(R.string.login)) }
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

/**
 * The log viewer. File + severity are chosen with compact
 * segmented rows; the body is a self-scrolling monospace tail that stays
 * at the newest lines (the log grows in time, the user reads from the
 * bottom). Copy works on the filtered tail; Clear confirms in the
 * destination. Reading happens in the destination (IO) - this composable is
 * pure presentation.
 */
@Composable
private fun LogSection(
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    fileLabels: List<String>,
    fileSelected: Int,
    onFileSelected: (Int) -> Unit,
    filterLabels: List<String>,
    filterSelected: Int,
    onFilterSelected: (Int) -> Unit,
    lines: List<String>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    val logScroll = rememberScrollState(initial = Int.MAX_VALUE)
    // Stick to the newest lines: on first open (initial value clamped at
    // layout) and after every fresh tail.
    LaunchedEffect(visible, lines) {
        if (visible) logScroll.animateScrollTo(logScroll.maxValue)
    }

    Column {
        Text(
            text = stringResource(R.string.log_section),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.log_help),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            fileLabels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = fileSelected == index,
                    onClick = { if (fileSelected != index) onFileSelected(index) },
                    shape = SegmentedButtonDefaults.itemShape(index, fileLabels.size),
                    modifier = Modifier.weight(1f),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            filterLabels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = filterSelected == index,
                    onClick = { if (filterSelected != index) onFilterSelected(index) },
                    shape = SegmentedButtonDefaults.itemShape(index, filterLabels.size),
                    modifier = Modifier.weight(1f),
                ) { Text(label) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onVisibleChange(!visible) },
                modifier = Modifier.weight(1f).a11yTarget(),
            ) {
                Text(stringResource(if (visible) R.string.log_hide else R.string.log_show))
            }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = onCopy,
                enabled = visible && lines.isNotEmpty(),
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(R.string.log_copy)) }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(
                onClick = onClear,
                enabled = visible,
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(R.string.log_clear))
            }
        }
        if (visible) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .verticalScroll(logScroll),
            ) {
                Text(
                    text = if (lines.isEmpty()) {
                        stringResource(R.string.log_empty)
                    } else {
                        lines.joinToString("\n")
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * A masked API-key field with a show/hide toggle and a clear
 * action. Persistence happens at every change (the value is a short
 * local settings string, not user data).
 */
@Composable
private fun ApiKeyField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    var visible by remember { mutableStateOf(false) }
    TextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation =
            if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            // Text toggle (the icons-core set of the current BOM carries no
            // visibility glyph; the word is clearer in any locale).
            TextButton(
                onClick = { visible = !visible },
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(if (visible) R.string.hide_key else R.string.show_key))
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    if (value.isNotEmpty()) {
        TextButton(onClick = onClear, modifier = Modifier.a11yTarget()) {
            Text(stringResource(R.string.clear_key))
        }
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}
