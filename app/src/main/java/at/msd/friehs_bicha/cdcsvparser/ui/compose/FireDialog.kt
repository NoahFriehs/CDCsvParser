package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
internal fun FireDialog(initial: FireSettings, onDismiss: () -> Unit, onSave: suspend (FireSettings?) -> Boolean) {
    fun text(v: Double?) = v?.let { LiabilityLine.formatDecimal(it) } ?: ""
    var expenses by remember { mutableStateOf(text(initial.expensesMonthly)) }
    var savings by remember { mutableStateOf(text(initial.savingsMonthly)) }
    var swr by remember { mutableStateOf(text(initial.swrPct)) }
    var realReturn by remember { mutableStateOf(text(initial.realReturnPct)) }
    var volatility by remember { mutableStateOf(text(initial.volatilityPct)) }
    var birth by remember { mutableStateOf(initial.birthYear?.toString() ?: "") }
    var retire by remember { mutableStateOf(initial.retireAge?.toString() ?: "") }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun save(settings: FireSettings?) {
        scope.launch { if (onSave(settings)) onDismiss() else error = true }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.fire_dialog_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                FireField(stringResource(R.string.fire_field_expenses), expenses) { expenses = it; error = false }
                FireField(stringResource(R.string.fire_field_savings), savings) { savings = it; error = false }
                FireField(stringResource(R.string.fire_field_swr), swr) { swr = it; error = false }
                FireField(stringResource(R.string.fire_field_return), realReturn, signed = true) { realReturn = it; error = false }
                FireField(stringResource(R.string.fire_field_volatility), volatility) { volatility = it; error = false }
                FireField(stringResource(R.string.fire_field_birth), birth, whole = true) { birth = it; error = false }
                FireField(stringResource(R.string.fire_field_retire), retire, whole = true) { retire = it; error = false }
                if (error) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.fire_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val settings = fireSettingsFrom(expenses, savings, swr, realReturn, volatility, birth, retire)
                    if (settings == null) error = true else save(settings)
                },
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(R.string.fire_save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { save(null) }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.fire_reset))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.fire_cancel))
                }
            }
        },
    )
}

/**
 * The dialog's text fields as settings, with the core's ranges checked up
 * front; null = a field is out of range. Commas count as decimal points.
 */
internal fun fireSettingsFrom(
    expenses: String,
    savings: String,
    swr: String,
    realReturn: String,
    volatility: String,
    birth: String,
    retire: String,
    currentYear: Int = LocalDate.now().year,
): FireSettings? {
    fun num(s: String) = TypedNumber.parse(s)?.takeIf { it.isFinite() }
    fun optNum(s: String): Result<Double?> =
        if (s.isBlank()) Result.success(null) else num(s)?.takeIf { it >= 0 }?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())
    fun optInt(s: String, range: IntRange): Result<Int?> =
        if (s.isBlank()) Result.success(null) else s.trim().toIntOrNull()?.takeIf { it in range }?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())
    val swrPct = num(swr)?.takeIf { it > 0 && it <= 20 } ?: return null
    val returnPct = num(realReturn)?.takeIf { it in -10.0..20.0 } ?: return null
    val volatilityPct = num(volatility)?.takeIf { it in 0.0..60.0 } ?: return null
    return FireSettings(
        swrPct = swrPct,
        expensesMonthly = optNum(expenses).getOrElse { return null },
        savingsMonthly = optNum(savings).getOrElse { return null },
        realReturnPct = returnPct,
        volatilityPct = volatilityPct,
        birthYear = optInt(birth, 1900..currentYear).getOrElse { return null },
        retireAge = optInt(retire, 30..100).getOrElse { return null },
    )
}

@Composable
private fun FireField(label: String, value: String, signed: Boolean = false, whole: Boolean = false, onChange: (String) -> Unit) {
    TextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                whole -> KeyboardType.Number
                signed -> KeyboardType.Text
                else -> KeyboardType.Decimal
            },
        ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
    )
}
