package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.runtime.produceState
import androidx.lifecycle.compose.LifecycleResumeEffect
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_no_symbols
import at.msd.friehs_bicha.cdcsvparser.shared.resources.needs_kept_data
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.LocalData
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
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
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberNotificationAccess
import at.msd.friehs_bicha.cdcsvparser.ui.platform.runPriceCheckNow
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
 * notification permission, the
 * notification rendering in the alerting package).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsSection() {

    // Hoisted before any coroutine lambda (stringResource is
    // composable-only).
    val title = stringResource(Res.string.alerts_section)
    val help = stringResource(if (LocalData.keeps) Res.string.alerts_help else Res.string.needs_kept_data)
    val addLabel = stringResource(Res.string.alerts_add)
    val emptyText = stringResource(Res.string.alerts_empty)
    val permissionHint = stringResource(Res.string.alerts_permission_hint)
    val openSettings = stringResource(Res.string.alerts_permission_open_settings)
    val armedText = stringResource(Res.string.alerts_armed)

    val section = rememberSheetSection(PriceAlertLine.KIND, PriceAlertLine::parse, { it.id }, load = false)
    var heldSymbols by remember { mutableStateOf<List<String>>(emptyList()) }
    val save = rememberSaveOnce()
    var dialog by remember { mutableStateOf<AlertDialogState?>(null) }

    val rows = section.rows

    val names by produceState(emptyMap<String, String>(), rememberModelPost()) {
        value = withContext(Dispatchers.Default) { Securities.fundNames(Core.allWalletsFeed.value.orEmpty()) }
    }
    // After each post, too: the first read may have met a busy core, and the worker fires alerts meanwhile.
    LaunchedEffect(rememberModelPost()) {
        // The sheet reads hop the cpp-core thread (a blocking join):
        // keep them off the UI thread.
        coreOrBusy { CoreService.sheetLines(PriceAlertLine.KIND) to CoreService.heldAlertSymbols() }?.let {
            section.show(it.first)
            heldSymbols = it.second
        }
    }

    // The POST_NOTIFICATIONS request (API 33+): fired contextually on the
    // first add. Denied = the hint row below (the CRUD keeps working and
    // the core keeps latching - granting later resumes delivery, at most
    // a missed notification while blocked). Below 33 the permission does
    // not exist (always treated as granted).
    var pendingAdd by remember { mutableStateOf(false) }
    var answers by remember { mutableIntStateOf(0) }
    val notifications = rememberNotificationAccess {
        answers++
        if (pendingAdd) {
            pendingAdd = false
            dialog = AlertDialogState(null)
        }
    }
    // Back from the system settings the answer can be another one.
    LifecycleResumeEffect(Unit) {
        answers++
        onPauseOrDispose { }
    }
    val notificationsEnabled = remember(notifications, answers) { notifications.enabled() }

    fun requestAdd() {
        pendingAdd = notifications.ask()
        if (!pendingAdd) dialog = AlertDialogState(null)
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
                    TextButton(onClick = { notifications.openSettings() }, modifier = Modifier.a11yTarget()) {
                        Text(openSettings)
                    }
                }
            }
        }
        // Why there is nothing to add (bank or card data only).
        if (section.loaded && heldSymbols.isEmpty()) SectionEmpty(stringResource(Res.string.alerts_no_symbols))
        if (rows.isEmpty()) {
            if (section.loaded && heldSymbols.isNotEmpty()) SectionEmpty(emptyText)
        } else {
            rows.forEach { row ->
                key(row.id) {
                    val raw = section.lineOf(row)
                    AlertEntryRow(
                        row = row,
                        names = names,
                        armedText = armedText,
                        onEdit = { dialog = AlertDialogState(row) },
                        onUndo = raw?.let(section::undoOf),
                        onDelete = { section.delete(row) },
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
        runPriceCheckNow?.let { runNow ->
            // The one-shot price pass (debug builds only): runs the
            // worker's full path - the price refresh and the core's
            // alert check - without waiting for the interval.
            OutlinedButton(
                onClick = runNow,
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
        names = names,
        coreRejected = section.coreRejected,
        onCoreRejectedChange = { section.coreRejected = it },
        onDismiss = {
            dialog = null
            section.coreRejected = false
        },
        // A refused line keeps the dialog open with the input intact.
        saving = save.saving,
        onSave = { line: String -> save { if (section.upsert(line) == true) dialog = null } },
    )
}

@Composable
private fun AlertEntryRow(
    row: PriceAlertLine,
    /** ISIN to fund name. */
    names: Map<String, String>,
    armedText: String,
    onEdit: () -> Unit,
    onDelete: suspend () -> Boolean?,
    onUndo: (suspend () -> Boolean?)?,
) {
    val directionText = stringResource(alertDirectionLabelRes(row.direction))
    val symbolText = Securities.label(row.symbol, names)
    val priceText = StringHelper.formatTypedPrice(row.thresholdEur)
    // With the price: one symbol can have several alerts.
    EditableEntry(name = "$symbolText · $priceText", onEdit = onEdit, onDelete = onDelete, onUndo = onUndo) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = symbolText,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = priceText,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.rowValue(),
            )
        }
        val detail = buildString {
            append(directionText)
            append(" \u00B7 ")
            val firedIso = row.firedIso
            if (row.fired && firedIso != null) {
                append(stringResource(Res.string.alerts_fired, isoStampText(firedIso)))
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
