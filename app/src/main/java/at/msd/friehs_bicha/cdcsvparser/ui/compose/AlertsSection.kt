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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.BuildConfig
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.AlertDirection
import at.msd.friehs_bicha.cdcsvparser.app.PriceAlertLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.work.PriceRefreshWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val title = stringResource(R.string.alerts_section)
    val help = stringResource(R.string.alerts_help)
    val addLabel = stringResource(R.string.alerts_add)
    val emptyText = stringResource(R.string.alerts_empty)
    val editLabel = stringResource(R.string.alerts_edit)
    val deleteLabel = stringResource(R.string.alerts_delete)
    val permissionHint = stringResource(R.string.alerts_permission_hint)
    val openSettings = stringResource(R.string.alerts_permission_open_settings)
    val armedText = stringResource(R.string.alerts_armed)
    val firedLabel = stringResource(R.string.alerts_fired)

    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var heldSymbols by remember { mutableStateOf<List<String>>(emptyList()) }
    var dialog by remember { mutableStateOf<AlertDialogState?>(null) }
    var coreRejected by remember { mutableStateOf(false) }
    var notificationsEnabled by remember {
        mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled())
    }

    val rows = remember(lines) { lines.mapNotNull { PriceAlertLine.parse(it) } }

    LaunchedEffect(Unit) {
        // The sheet reads hop the cpp-core thread (a blocking join):
        // keep them off the UI thread.
        withContext(Dispatchers.IO) {
            lines = CoreService.sheetLines(PriceAlertLine.KIND)
            heldSymbols = CoreService.heldAlertSymbols()
        }
    }

    suspend fun reload() {
        lines = withContext(Dispatchers.IO) { CoreService.sheetLines(PriceAlertLine.KIND) }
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
            )
            OutlinedButton(
                onClick = { requestAdd() },
                enabled = heldSymbols.isNotEmpty() || (dialog != null),
                modifier = Modifier.a11yTarget(),
            ) {
                Text(addLabel)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = help,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        if (!notificationsEnabled) {
            // The delivery is blocked: the state still latches in the
            // core, the CRUD works, the notifications wait for the grant.
            Text(
                text = permissionHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = { openNotificationSettings() }, modifier = Modifier.a11yTarget()) {
                Text(openSettings)
            }
        }
        if (rows.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            rows.forEach { row ->
                AlertEntryRow(
                    row = row,
                    editLabel = editLabel,
                    deleteLabel = deleteLabel,
                    armedText = armedText,
                    firedLabel = firedLabel,
                    onEdit = { dialog = AlertDialogState(row) },
                    onDelete = {
                        scope.launch {
                            // Delete = core upsert + auto-save (a full state
                            // file write): the blocking hop stays off the UI.
                            val ok = withContext(Dispatchers.IO) {
                                CoreService.sheetDeleteEntry(PriceAlertLine.KIND + row.id)
                            }
                            if (ok) reload()
                        }
                    },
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
                Text(stringResource(R.string.alerts_run_now_debug))
            }
        }
    }

    val openDialog = dialog ?: return
    PriceAlertDialog(
        state = openDialog,
        heldSymbols = heldSymbols,
        coreRejected = coreRejected,
        onCoreRejectedChange = { coreRejected = it },
        onDismiss = {
            dialog = null
            coreRejected = false
        },
        onSave = { line: String ->
            scope.launch {
                // The core hop blocks on the caller (upsert + auto-save,
                // a full state file write): run it off the UI thread.
                val ok = withContext(Dispatchers.IO) { CoreService.sheetUpsert(line) }
                if (ok) {
                    dialog = null
                    coreRejected = false
                    reload()
                } else {
                    // The core validator rejected the line: keep the
                    // dialog open with the input intact and flag it.
                    coreRejected = true
                }
            }
        },
    )
}

@Composable
private fun AlertEntryRow(
    row: PriceAlertLine,
    editLabel: String,
    deleteLabel: String,
    armedText: String,
    firedLabel: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val directionText = stringResource(alertDirectionLabelRes(row.direction))
    Column(modifier = Modifier.fillMaxWidth()) {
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
            if (row.fired && row.firedIso != null) {
                append(String.format(firedLabel, row.firedIso))
            } else {
                append(armedText)
            }
        }
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            TextButton(onClick = onEdit, modifier = Modifier.a11yTarget()) {
                Text(editLabel)
            }
            TextButton(onClick = onDelete, modifier = Modifier.a11yTarget()) {
                Text(deleteLabel)
            }
        }
    }
}

/**
 * The (en+de) string resource of a direction token - the display channel
 * of the core's vocabulary.
 */
private fun alertDirectionLabelRes(direction: AlertDirection): Int =
    when (direction) {
        AlertDirection.Above -> R.string.alert_direction_above
        AlertDirection.Below -> R.string.alert_direction_below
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
