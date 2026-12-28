package at.msd.friehs_bicha.cdcsvparser.ui.compose.tax

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.ReceivedMark
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift_both
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift_cost
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift_cost_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift_day
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift_day_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_gift_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_open
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_own
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_payment
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_payment_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_state_gift
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_state_payment
import at.msd.friehs_bicha.cdcsvparser.shared.resources.received_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_save
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.line
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

internal enum class Sender { OWN, GIFT, PAYMENT }

/**
 * The dialog's two kinds of error: [invalid] = a field the user must fix,
 * [refused] = the core did not accept the save (nothing was saved).
 */
internal class ReceivedErrors {
    var invalid by mutableStateOf(false)
        private set
    var refused by mutableStateOf(false)
        private set

    fun fieldsInvalid() {
        invalid = true
        refused = false
    }

    /** A field edit or another sender: both errors belong to the old input. */
    fun edited() {
        invalid = false
        refused = false
    }

    fun saved(ok: Boolean) {
        refused = !ok
    }
}

/**
 * An incoming transfer's sender: the user's own wallet (no mark), a gift or
 * a payment. [mark] = the current mark; [onChanged] after a save or removal.
 */
@Composable
internal fun ReceivedSection(
    coin: String,
    minute: String,
    amount: Double,
    mark: ReceivedMark?,
    /** The core answered: until then "no mark" is not known, and a save could drop the stored donor cost. */
    known: Boolean = true,
    onChanged: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    // The section's scope: a cancelled dialog must not hide that its save landed.
    val scope = rememberCoroutineScope()
    if (mark != null) {
        Text(
            text = stringResource(if (mark.gift) Res.string.received_state_gift else Res.string.received_state_payment),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    OutlinedButton(onClick = { open = true }, enabled = known, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).a11yTarget()) {
        Text(stringResource(Res.string.received_open))
    }
    if (open) {
        ReceivedDialog(coin, minute, amount, mark, scope, onDismiss = { open = false }, onChanged = {
            open = false
            onChanged()
        })
    }
}

@Composable
private fun ReceivedDialog(
    coin: String,
    minute: String,
    amount: Double,
    mark: ReceivedMark?,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    var sender by rememberSaveable {
        mutableStateOf(
            when {
                mark == null -> Sender.OWN
                mark.gift -> Sender.GIFT
                else -> Sender.PAYMENT
            },
        )
    }
    var cost by rememberSaveable { mutableStateOf(mark?.basisEur?.let { TypedNumber.editText(it) }.orEmpty()) }
    var day by rememberSaveable { mutableStateOf(mark?.acqDay?.toString().orEmpty()) }
    val errors = remember { ReceivedErrors() }
    var saving by remember { mutableStateOf(false) }
    fun write(block: () -> Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            val ok = coreOrBusy { block() }
            saving = false
            if (ok == null) return@launch
            errors.saved(ok)
            if (ok) onChanged()
        }
    }
    fun select(next: Sender) {
        if (next != sender) errors.edited()
        sender = next
    }
    // The donor's cost and day go together; both empty = cost 0 (warned on the Tax screen).
    val basis = cost.takeIf { it.isNotBlank() }?.let(TaxLines::parseAmount)
    val acq = day.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
    // The day decides the tax rule: one after the arrival is a typing error.
    val arrived = runCatching { LocalDate.parse(minute.take(10)) }.getOrNull() ?: LocalDate.now()
    val costHint = if (!errors.invalid) null else when {
        cost.isBlank() -> Res.string.received_gift_both
        basis == null -> Res.string.received_gift_cost_invalid
        else -> null
    }
    val dayHint = if (!errors.invalid) null else when {
        day.isBlank() -> Res.string.received_gift_both
        acq == null || acq > arrived -> Res.string.received_gift_day_invalid
        else -> null
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.received_title)) },
        text = {
            Column(Modifier.pcVerticalScroll(rememberScrollState())) {
                SenderOption(stringResource(Res.string.received_own), sender == Sender.OWN) { select(Sender.OWN) }
                SenderOption(stringResource(Res.string.received_gift), sender == Sender.GIFT) { select(Sender.GIFT) }
                if (sender == Sender.GIFT) {
                    Text(stringResource(Res.string.received_gift_hint), style = MaterialTheme.typography.bodySmall)
                    TextField(
                        value = cost,
                        onValueChange = {
                            cost = it
                            errors.edited()
                        },
                        label = { Text(stringResource(Res.string.received_gift_cost)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = costHint != null,
                        supportingText = costHint?.let { { Text(stringResource(it)) } },
                    )
                    TextField(
                        value = day,
                        onValueChange = {
                            day = it
                            errors.edited()
                        },
                        label = { Text(stringResource(Res.string.received_gift_day)) },
                        singleLine = true,
                        isError = dayHint != null,
                        supportingText = dayHint?.let { { Text(stringResource(it)) } },
                    )
                }
                SenderOption(stringResource(Res.string.received_payment), sender == Sender.PAYMENT) { select(Sender.PAYMENT) }
                if (sender == Sender.PAYMENT) {
                    Text(stringResource(Res.string.received_payment_hint), style = MaterialTheme.typography.bodySmall)
                }
                if (errors.refused) {
                    Text(
                        stringResource(Res.string.received_save_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when (sender) {
                    Sender.OWN -> if (mark == null) onDismiss()
                    else write { CoreService.sheetDeleteEntry(ReceivedMark.keyOf(coin, minute, amount)) }
                    Sender.PAYMENT -> write { CoreService.sheetUpsert(ReceivedMark(coin, minute, amount, gift = false).line()) }
                    Sender.GIFT -> {
                        val bothEmpty = cost.isBlank() && day.isBlank()
                        if (!bothEmpty && (basis == null || acq == null || acq > arrived)) {
                            errors.fieldsInvalid()
                        } else {
                            write { CoreService.sheetUpsert(ReceivedMark(coin, minute, amount, gift = true, basis, acq).line()) }
                        }
                    }
                }
            }, enabled = !saving) { Text(stringResource(Res.string.tax_deemed_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
internal fun SenderOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.selectable(selected = selected, onClick = onSelect, role = Role.RadioButton).a11yTarget(),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}
