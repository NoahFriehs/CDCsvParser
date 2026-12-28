package at.msd.friehs_bicha.cdcsvparser.ui.compose.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.api_keys_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.api_keys_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cc_key_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cg_key_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_behind
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_last
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_last_unknown
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_now
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_backup_section
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_apply
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cloud_password_pending
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_account
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_all_data_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_price_caches
import at.msd.friehs_bicha.cdcsvparser.shared.resources.delete_price_caches_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_data
import at.msd.friehs_bicha.cdcsvparser.shared.resources.export_data_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state
import at.msd.friehs_bicha.cdcsvparser.shared.resources.earlier_state_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_open
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_open_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.full_copy_save_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_notifications_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_data_local
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_data_local_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_blocks_start
import at.msd.friehs_bicha.cdcsvparser.shared.resources.keep_nothing_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.language_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.language_system
import at.msd.friehs_bicha.cdcsvparser.shared.resources.language_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.logout
import at.msd.friehs_bicha.cdcsvparser.shared.resources.more_alerts_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.pc_data_folder
import at.msd.friehs_bicha.cdcsvparser.shared.resources.pc_keep_data_local_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.pc_keep_nothing_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_mode_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.privacy_mode_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profiles_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.secure_screens_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.secure_screens_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_page_notifications
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_signed_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_advanced
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_ai
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_keep_nothing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_keep_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_keep_on
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_privacy_off
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_privacy_on
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_signed_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_signed_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.settings_summary_sources
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_basis_30d_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.summary_delta_basis_30d_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CutText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.nav.setPrivacy
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceStore
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.SecureScreens
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The category list with each category's state, and "Delete all data". */
@Composable
internal fun SettingsHome(
    keepLocal: Boolean,
    keepNothing: Boolean,
    isSignedIn: Boolean,
    accountAvailable: Boolean,
    sourcesAvailable: Boolean,
    onOpenPage: (SettingsPage) -> Unit,
    onOpenNotifications: () -> Unit,
    onDeleteAllData: () -> Unit,
) {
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
            SettingsPage.SOURCES -> sourcesAvailable
            else -> true
        }
        if (shown) {
            CategoryRow(entry.icon, stringResource(entry.title), summaries.getValue(entry)) { onOpenPage(entry) }
        }
        // Only where they can be delivered.
        if (entry == SettingsPage.SOURCES && pcSettings?.notifies != false) {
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
        onClick = onDeleteAllData,
        danger = true,
    )
}

/** The account page while signed in: sign-out, the cloud backup's key, deleting the account. */
@Composable
internal fun SignedInAccount(
    cloudBackupNote: StringResource?,
    onCloudBackupNote: () -> Unit,
    lastCloudBackup: String?,
    cloudKeyModelOptions: List<String>,
    cloudKeyModelSelected: Int,
    onCloudKeyModelSelected: (Int) -> Unit,
    cloudPasswordPending: Boolean,
    cloudPassword: String,
    onCloudPasswordChange: (String) -> Unit,
    cloudPasswordApplyEnabled: Boolean,
    onCloudPasswordApply: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAccount: () -> Unit,
) {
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
    // The backup from elsewhere is asked about first, from the note above.
    SettingsAction(
        title = stringResource(Res.string.cloud_backup_now),
        supporting = lastCloudBackup?.let { stringResource(Res.string.cloud_backup_last, it) }
            ?: stringResource(Res.string.cloud_backup_last_unknown),
        onClick = onCloudBackupNote,
    )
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
}

/** Privacy, screen protection, the delta's basis and the display currency. */
@Composable
internal fun DisplayPage(deltaBasis30d: Boolean, onDeltaBasis30dChange: (Boolean) -> Unit) {
    SwitchRow(
        label = stringResource(Res.string.privacy_mode_title),
        supporting = stringResource(Res.string.privacy_mode_hint),
        checked = Privacy.hidden,
        enabled = true,
        onCheckedChange = { setPrivacy(it) },
    )
    // No desktop system keeps a window out of screenshots.
    if (pcSettings == null) {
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
    }
    SwitchRow(
        label = stringResource(Res.string.summary_delta_basis_30d_title),
        supporting = stringResource(Res.string.summary_delta_basis_30d_hint),
        checked = deltaBasis30d,
        enabled = true,
        onCheckedChange = onDeltaBasis30dChange,
    )
    Spacer(Modifier.height(16.dp))
    DisplayCurrencySection()
    if (pcSettings != null) LanguageSection()
}

/** The app's language on a PC: a phone has this in its own settings. */
@Composable
private fun LanguageSection() {
    var chosen by remember { mutableStateOf(UiPrefs.language) }
    val options = listOf("" to stringResource(Res.string.language_system), "de" to "Deutsch", "en" to "English")
    Spacer(Modifier.height(16.dp))
    Text(stringResource(Res.string.language_title), style = MaterialTheme.typography.bodyLarge)
    Text(
        text = stringResource(Res.string.language_hint),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (tag, label) ->
            SegmentedButton(
                selected = tag == chosen,
                onClick = {
                    chosen = tag
                    PreferenceStore.saveInBackground { UiPrefs.language = tag }
                },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
                modifier = Modifier.a11yTarget(),
            ) { Text(label) }
        }
    }
}

/** The two halves of a full copy, and the way back to an earlier state of the save. */
class FullCopyActions(val onSave: () -> Unit, val onOpen: () -> Unit, val onGoBack: () -> Unit)

/** What stays on the device, the export, the full copy, the import profiles and the price caches. */
@Composable
internal fun DataPage(
    keepLocal: Boolean,
    onKeepLocalChange: (Boolean) -> Unit,
    keepNothing: Boolean,
    onKeepNothingChange: (Boolean) -> Unit,
    onExportData: () -> Unit,
    /** "Save everything to a file" and "Open a saved file"; null hides them. */
    fullCopy: FullCopyActions?,
    onShowProfiles: () -> Unit,
    onDeletePriceCaches: () -> Unit,
) {
    SwitchRow(
        label = stringResource(Res.string.keep_data_local),
        supporting = stringResource(
            when {
                keepNothing -> Res.string.keep_nothing_blocks_start
                pcSettings != null -> Res.string.pc_keep_data_local_hint
                else -> Res.string.keep_data_local_hint
            },
        ),
        checked = keepLocal && !keepNothing,
        enabled = !keepNothing,
        onCheckedChange = onKeepLocalChange,
    )
    SwitchRow(
        label = stringResource(Res.string.keep_nothing),
        supporting = stringResource(if (pcSettings != null) Res.string.pc_keep_nothing_hint else Res.string.keep_nothing_hint),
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
    if (fullCopy != null) {
        SettingsAction(
            title = stringResource(Res.string.full_copy_save),
            supporting = stringResource(Res.string.full_copy_save_hint),
            onClick = fullCopy.onSave,
        )
        SettingsAction(
            title = stringResource(Res.string.full_copy_open),
            supporting = stringResource(Res.string.full_copy_open_hint),
            onClick = fullCopy.onOpen,
        )
        SettingsAction(
            title = stringResource(Res.string.earlier_state),
            supporting = stringResource(Res.string.earlier_state_hint),
            onClick = fullCopy.onGoBack,
        )
    }
    SettingsAction(
        title = stringResource(Res.string.profiles_title),
        supporting = stringResource(Res.string.profiles_hint),
        onClick = onShowProfiles,
    )
    SettingsAction(
        title = stringResource(Res.string.delete_price_caches),
        supporting = stringResource(Res.string.delete_price_caches_hint),
        onClick = onDeletePriceCaches,
    )
    pcSettings?.let {
        Spacer(Modifier.height(8.dp))
        Text(
            text = stringResource(Res.string.pc_data_folder, it.dataFolder),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The price providers' keys, entered at run time. */
@Composable
internal fun PriceApiKeys(
    coingeckoKey: String,
    coingeckoKeyStored: Boolean,
    onCoinGeckoKeyChange: (String) -> Unit,
    cryptocompareKey: String,
    cryptocompareKeyStored: Boolean,
    onCryptoCompareKeyChange: (String) -> Unit,
) {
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
        supportingContent = { CutText(summary) },
        leadingContent = { Icon(painterResource(icon), contentDescription = null) },
        trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick).a11yTarget(),
    )
}

/** One tappable settings line: a title, an optional explanation; error-toned when [danger]. */
@Composable
internal fun SettingsAction(title: String, supporting: String?, onClick: () -> Unit, danger: Boolean = false) {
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
