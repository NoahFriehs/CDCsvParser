package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.ReceivedMark
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import java.time.LocalDate
import kotlinx.coroutines.launch

private enum class Sender { OWN, GIFT, PAYMENT }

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
    onChanged: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    if (mark != null) {
        Text(
            text = stringResource(if (mark.gift) R.string.received_state_gift else R.string.received_state_payment),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
    }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).a11yTarget()) {
        Text(stringResource(R.string.received_open))
    }
    if (open) {
        ReceivedDialog(coin, minute, amount, mark, onDismiss = { open = false }, onChanged = {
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
    var invalid by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun write(block: () -> Boolean) {
        scope.launch {
            val ok = coreOrBusy { block() } ?: return@launch
            if (ok) onChanged() else invalid = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.received_title)) },
        text = {
            Column {
                SenderOption(stringResource(R.string.received_own), sender == Sender.OWN) { sender = Sender.OWN }
                SenderOption(stringResource(R.string.received_gift), sender == Sender.GIFT) { sender = Sender.GIFT }
                if (sender == Sender.GIFT) {
                    Text(stringResource(R.string.received_gift_hint), style = MaterialTheme.typography.bodySmall)
                    TextField(
                        value = cost,
                        onValueChange = {
                            cost = it
                            invalid = false
                        },
                        label = { Text(stringResource(R.string.received_gift_cost)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        isError = invalid,
                    )
                    TextField(
                        value = day,
                        onValueChange = {
                            day = it
                            invalid = false
                        },
                        label = { Text(stringResource(R.string.received_gift_day)) },
                        singleLine = true,
                        isError = invalid,
                    )
                }
                SenderOption(stringResource(R.string.received_payment), sender == Sender.PAYMENT) { sender = Sender.PAYMENT }
                if (sender == Sender.PAYMENT) {
                    Text(stringResource(R.string.received_payment_hint), style = MaterialTheme.typography.bodySmall)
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
                        // The donor's cost and day go together; both empty = cost 0 (warned on the Tax screen).
                        val basis = cost.takeIf { it.isNotBlank() }?.let(TaxLines::parseAmount)
                        val acq = day.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it.trim()) }.getOrNull() }
                        val bothEmpty = cost.isBlank() && day.isBlank()
                        if (!bothEmpty && (basis == null || acq == null || acq.isAfter(LocalDate.now()))) {
                            invalid = true
                        } else {
                            write { CoreService.sheetUpsert(ReceivedMark(coin, minute, amount, gift = true, basis, acq).line()) }
                        }
                    }
                }
            }) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) } },
    )
}

@Composable
private fun SenderOption(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.selectable(selected = selected, onClick = onSelect, role = Role.RadioButton).a11yTarget(),
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, modifier = Modifier.padding(start = 8.dp))
    }
}
