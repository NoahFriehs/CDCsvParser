package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** One fund's deemed distribution for a year: save, or remove an entered one. */
@Composable
internal fun DeemedDialog(
    fund: TaxLines.DeemedFund,
    label: String,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by remember(fund) { mutableStateOf(fund.eur?.let { TypedNumber.editText(it) }.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun write(block: () -> Boolean) {
        scope.launch {
            val ok = coreOrBusy { block() } ?: return@launch
            if (ok) onChanged() else failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$label · ${fund.year}") },
        text = {
            Column {
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                        failed = false
                    },
                    label = { Text(stringResource(R.string.tax_deemed_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (fund.covered) {
                    Text(
                        stringResource(R.string.tax_deemed_covered),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (invalid || failed) {
                    Text(
                        stringResource(if (invalid) R.string.tax_deemed_invalid else R.string.tax_deemed_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val eur = TaxLines.parseAmount(text)
                    if (eur == null) {
                        invalid = true
                    } else {
                        write { CoreService.sheetUpsert(TaxLines.deemedLine(fund.year, fund.isin, eur)) }
                    }
                },
            ) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (fund.eur != null) {
                    TextButton(onClick = { write { CoreService.sheetDeleteEntry(TaxLines.deemedKey(fund.year, fund.isin)) } }) {
                        Text(stringResource(R.string.tax_deemed_remove))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** A year's foreign withholding tax (one entry per year): save, or remove an entered one. */
@Composable
internal fun ForeignTaxDialog(year: Int, current: Double?, onDismiss: () -> Unit, onChanged: () -> Unit) {
    var text by remember { mutableStateOf(current?.let { E1kvLines.formAmount(it) }.orEmpty()) }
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
        title = { Text(stringResource(R.string.e1kv_wht_title, year)) },
        text = {
            Column {
                Text(stringResource(R.string.e1kv_wht_hint), style = MaterialTheme.typography.bodySmall)
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.tax_deemed_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = invalid,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val eur = TaxLines.parseAmount(text)
                if (eur == null) invalid = true
                else write { CoreService.sheetUpsert(E1kvLines.foreignTaxLine(year, eur)) }
            }) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = { write { CoreService.sheetDeleteEntry(E1kvLines.foreignTaxKey(year)) } }) {
                        Text(stringResource(R.string.tax_deemed_remove))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** A price the history cannot answer, entered by hand: save, or remove an entered one. */
@Composable
internal fun TaxPriceDialog(
    kind: String,
    symbol: String,
    day: LocalDate,
    current: Double?,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    var text by remember { mutableStateOf(current?.let { TypedNumber.editText(it) }.orEmpty()) }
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
        title = { Text(stringResource(R.string.tax_price_title, symbol, dayText(day))) },
        text = {
            Column {
                Text(stringResource(R.string.tax_price_hint, symbol), style = MaterialTheme.typography.bodySmall)
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.tax_price_field)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = invalid,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val eur = TypedNumber.parse(text)?.takeIf { it.isFinite() && it > 0.0 }
                if (eur == null) invalid = true
                else write { CoreService.sheetUpsert(TaxPriceLine(kind, symbol, day, eur).line()) }
            }) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = { write { CoreService.sheetDeleteEntry(TaxPriceLine.keyOf(kind, symbol, day)) } }) {
                        Text(stringResource(R.string.tax_deemed_remove))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
