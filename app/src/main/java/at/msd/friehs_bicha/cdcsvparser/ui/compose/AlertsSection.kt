package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.BuildConfig
import at.msd.friehs_bicha.cdcsvparser.app.AlertDirection
import at.msd.friehs_bicha.cdcsvparser.app.PriceAlertLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_above
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alert_direction_below
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_armed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_fired
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_permission_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_permission_open_settings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_run_now_debug
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_section
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.work.PriceRefreshWorker
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The dialog state: [initial] = null is an add, a parsed row is an edit. */
data class AlertDialogState(val initial: PriceAlertLine?)

/**
 * The balance-sheet ALERTS section of the settings screen: user-maintained
 * price alerts (per held symbol, ABOVE/BELOW a threshold) + the implicit
 * goal-achieved alert per goal. The CORE owns everything that is state:
 * the serde line, the latched crossing automaton, the evaluation on the
 * worker's price pass and the persistence in its own save. The app owns
 * the delivery: this UI (the CRUD via the sheet lines, the
 * [android.Manifest.permission.POST_NOTIFICATIONS] permission, the
 * notification rendering in the alerting package).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Hoisted before any coroutine lambda (stringResource is
    // composable-only).
    val title = stringResource(Res.string.alerts_section)
    val help = stringResource(Res.string.alerts_help)
    val addLabel = stringResource(Res.string.alerts_add)
    val emptyText = stringResource(Res.string.alerts_empty)
    val permissionHint = stringResource(Res.string.alerts_permission_hint)
    val openSettings = stringResource(Res.string.alerts_permission_open_settings)
    val armedText = stringResource(Res.string.alerts_armed)

    val section = rememberSheetSection(PriceAlertLine.KIND, PriceAlertLine::parse, { it.id }, load = false)
    var heldSymbols by remember { mutableStateOf<List<String>>(emptyList()) }
    var dialog by remember { mutableStateOf<AlertDialogState?>(null) }
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }

    val rows = section.rows

    LaunchedEffect(Unit) {
        // The sheet reads hop the cpp-core thread (a blocking join):
        // keep them off the UI thread.
        coreOrBusy { CoreService.sheetLines(PriceAlertLine.KIND) to CoreService.heldAlertSymbols() }?.let {
            section.lines = it.first
            heldSymbols = it.second
        }
    }

    // The POST_NOTIFICATIONS request (API 33+): fired contextually on the
    // first add. Denied = the hint row below (the CRUD keeps working and
    // the core keeps latching - granting later resumes delivery, at most
    // a missed notification while blocked). Below 33 the permission does
    // not exist (always treated as granted).
    var pendingAdd by remember { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            notificationsEnabled =
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            if (pendingAdd) {
                pendingAdd = false
                dialog = AlertDialogState(null)
            }
        }

    fun requestAdd() {
        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        if (needsPermission) {
            pendingAdd = true
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            dialog = AlertDialogState(null)
        }
    }

    fun openNotificationSettings() {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        context.startActivity(intent)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(
            title = title,
            help = help,
            addLabel = addLabel,
            onAdd = { requestAdd() },
            addEnabled = heldSymbols.isNotEmpty() || (dialog != null),
        )
        if (!notificationsEnabled) {
            // The delivery is blocked: the alerts are still checked, the
            // notifications wait for the grant. A banner with its fix.
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = permissionHint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    TextButton(onClick = { openNotificationSettings() }, modifier = Modifier.a11yTarget()) {
                        Text(openSettings)
                    }
                }
            }
        }
        if (rows.isEmpty()) {
            SectionEmpty(emptyText)
        } else {
            rows.forEach { row ->
                val raw = section.lineOf(row)
                AlertEntryRow(
                    row = row,
                    armedText = armedText,
                    onEdit = { dialog = AlertDialogState(row) },
                    onUndo = raw?.let(section::undoOf),
                    onDelete = { scope.launch { section.delete(row) } },
                )
                Spacer(Modifier.height(8.dp))
            }
        }
        if (BuildConfig.DEBUG) {
            // The one-shot price pass (debug builds only): runs the
            // worker's full path - the price refresh and the core's
            // alert check - without waiting for the interval.
            OutlinedButton(
                onClick = { PriceRefreshWorker.runOnceNow(context) },
                modifier = Modifier.fillMaxWidth().a11yTarget(),
            ) {
                Text(stringResource(Res.string.alerts_run_now_debug))
            }
        }
    }

    val openDialog = dialog ?: return
    PriceAlertDialog(
        state = openDialog,
        heldSymbols = heldSymbols,
        coreRejected = section.coreRejected,
        onCoreRejectedChange = { section.coreRejected = it },
        onDismiss = {
            dialog = null
            section.coreRejected = false
        },
        // A refused line keeps the dialog open with the input intact.
        onSave = { line: String -> scope.launch { if (section.upsert(line) == true) dialog = null } },
    )
}

@Composable
private fun AlertEntryRow(
    row: PriceAlertLine,
    armedText: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onUndo: (suspend () -> Boolean?)?,
) {
    val directionText = stringResource(alertDirectionLabelRes(row.direction))
    EditableEntry(onEdit = onEdit, onDelete = onDelete, onUndo = onUndo) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = row.symbol,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = StringHelper.formatAmountToString(row.thresholdEur),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        val detail = buildString {
            append(directionText)
            append(" \u00B7 ")
            val firedIso = row.firedIso
            if (row.fired && firedIso != null) {
                append(stringResource(Res.string.alerts_fired, firedIso))
            } else {
                append(armedText)
            }
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * The (en+de) string resource of a direction token - the display channel
 * of the core's vocabulary.
 */
private fun alertDirectionLabelRes(direction: AlertDirection): StringResource =
    when (direction) {
        AlertDirection.Above -> Res.string.alert_direction_above
        AlertDirection.Below -> Res.string.alert_direction_below
    }

/** More -> Alerts: the section on its own scrolling page. */
@Composable
fun AlertsScreen() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        AlertsSection()
    }
}
