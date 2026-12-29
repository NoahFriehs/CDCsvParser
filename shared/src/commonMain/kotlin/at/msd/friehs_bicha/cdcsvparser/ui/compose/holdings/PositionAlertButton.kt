package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import at.msd.friehs_bicha.cdcsvparser.app.PriceAlertLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.heldAlertSymbols
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_add_for_position
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_permission_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.alerts_saved
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_notifications_24
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSaveOnce
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSheetSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.showNow
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberNotificationAccess
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/**
 * The bell on a position's page: a new price alert with [symbol] filled in.
 * The list of alerts stays in the settings. Nothing where no alert can be
 * set: a closed position, or a system that shows no notifications.
 */
@Composable
internal fun PositionAlertButton(symbol: String, /** The fund's name; null = the symbol is the name. */ name: String?) {
    if (pcSettings?.notifies == false) return
    val held by produceState(emptyList<String>(), rememberModelPost()) {
        value = coreAnswer { CoreService.heldAlertSymbols() }
    }
    if (symbol !in held) return
    val section = rememberSheetSection(PriceAlertLine.KIND, PriceAlertLine::parse, { it.id }, load = false)
    val save = rememberSaveOnce()
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val saved = stringResource(Res.string.alerts_saved)
    val blocked = stringResource(Res.string.alerts_permission_hint)
    var open by remember(symbol) { mutableStateOf(false) }
    var asked by remember { mutableStateOf(false) }
    val notifications = rememberNotificationAccess {
        if (asked) open = true
        asked = false
    }
    val label = stringResource(Res.string.alerts_add_for_position)
    HintIconButton(label, onClick = {
        // The dialog follows the answer, whatever it is: a blocked alert waits for the permission.
        asked = notifications.ask()
        if (!asked) open = true
    }) {
        Icon(painterResource(Res.drawable.ic_notifications_24), contentDescription = label)
    }
    if (!open) return
    PriceAlertDialog(
        state = remember { AlertDialogState(null) },
        heldSymbols = held,
        names = if (name == null) emptyMap() else mapOf(symbol to name),
        coreRejected = section.coreRejected,
        onCoreRejectedChange = { section.coreRejected = it },
        onDismiss = {
            open = false
            section.coreRejected = false
        },
        saving = save.saving,
        onSave = { line ->
            save {
                if (section.upsert(line) == true) {
                    open = false
                    scope.launch { snackbar?.showNow(if (notifications.enabled()) saved else blocked) }
                }
            }
        },
        startSymbol = symbol,
    )
}
