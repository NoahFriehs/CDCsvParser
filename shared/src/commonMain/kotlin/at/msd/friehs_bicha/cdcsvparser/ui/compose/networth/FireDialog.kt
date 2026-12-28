package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_birth_needed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_birth
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_end_age
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_expenses
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_inflation
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_pension
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_pension_age
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_retire
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_return
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_savings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_savings_indexed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_stop
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_swr
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_field_volatility
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_reset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_save
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FireDialog(initial: FireSettings, onDismiss: () -> Unit, onSave: suspend (FireSettings?) -> Boolean?) {
    fun text(v: Double?) = v?.let { TypedNumber.editText(it) } ?: ""
    var expenses by remember { mutableStateOf(text(initial.expensesMonthly)) }
    var savings by remember { mutableStateOf(text(initial.savingsMonthly)) }
    var swr by remember { mutableStateOf(text(initial.swrPct)) }
    var returnPct by remember { mutableStateOf(text(initial.returnPct)) }
    var volatility by remember { mutableStateOf(text(initial.volatilityPct)) }
    var birth by remember { mutableStateOf(initial.birthYear?.toString() ?: "") }
    var retire by remember { mutableStateOf(initial.retireAge?.toString() ?: "") }
    var inflation by remember { mutableStateOf(text(initial.inflationPct)) }
    var pension by remember { mutableStateOf(text(initial.pensionMonthly)) }
    var pensionAge by remember { mutableStateOf(initial.pensionAge?.toString() ?: "") }
    var endAge by remember { mutableStateOf(initial.endAge?.toString() ?: "") }
    var stop by remember { mutableStateOf(initial.stopMonth?.toString() ?: initial.stopAge?.toString() ?: "") }
    var savingsIndexed by remember { mutableStateOf(initial.savingsIndexed) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun save(settings: FireSettings?) {
        scope.launch {
            when (onSave(settings)) {
                true -> onDismiss()
                false -> error = true
                null -> Unit   // a busy core (said in the snackbar): the values are fine, Save again
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.fire_dialog_title)) },
        text = {
            Column(modifier = Modifier.pcVerticalScroll(rememberScrollState())) {
                FireField(stringResource(Res.string.fire_field_expenses), expenses) { expenses = it; error = false }
                FireField(stringResource(Res.string.fire_field_savings), savings) { savings = it; error = false }
                // The whole row toggles, so the label is the switch's accessible name.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = savingsIndexed, role = Role.Switch, onValueChange = { savingsIndexed = it })
                        .padding(vertical = 8.dp),
                ) {
                    Text(stringResource(Res.string.fire_field_savings_indexed), modifier = Modifier.weight(1f))
                    Switch(checked = savingsIndexed, onCheckedChange = null)
                }
                FireField(stringResource(Res.string.fire_field_swr), swr) { swr = it; error = false }
                FireField(stringResource(Res.string.fire_field_return), returnPct, signed = true) { returnPct = it; error = false }
                FireField(stringResource(Res.string.fire_field_inflation), inflation, signed = true) { inflation = it; error = false }
                FireField(stringResource(Res.string.fire_field_volatility), volatility) { volatility = it; error = false }
                FireField(stringResource(Res.string.fire_field_birth), birth, whole = true) { birth = it; error = false }
                FireField(stringResource(Res.string.fire_field_retire), retire, whole = true) { retire = it; error = false }
                FireField(stringResource(Res.string.fire_field_stop), stop, signed = true) { stop = it; error = false }
                FireField(stringResource(Res.string.fire_field_pension), pension) { pension = it; error = false }
                FireField(stringResource(Res.string.fire_field_pension_age), pensionAge, whole = true) { pensionAge = it; error = false }
                FireField(stringResource(Res.string.fire_field_end_age), endAge, whole = true) { endAge = it; error = false }
                if (error) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(
                            if (ageNeedsBirthYear(birth, pensionAge, endAge, stop)) Res.string.fire_birth_needed else Res.string.fire_invalid,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val settings = fireSettingsFrom(
                        expenses, savings, swr, returnPct, volatility, birth, retire,
                        inflation = inflation, pension = pension, pensionAge = pensionAge, endAge = endAge, stop = stop,
                        savingsIndexed = savingsIndexed,
                    )
                    if (settings == null) error = true else save(settings)
                },
                modifier = Modifier.a11yTarget(),
            ) { Text(stringResource(Res.string.fire_save)) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { save(null) }, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.fire_reset))
                }
                TextButton(onClick = onDismiss, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(Res.string.cancel))
                }
            }
        },
    )
}

/** An age of the plan that means nothing without a birth year. */
internal fun ageNeedsBirthYear(birth: String, pensionAge: String, endAge: String, stop: String): Boolean =
    birth.isBlank() && (pensionAge.isNotBlank() || endAge.isNotBlank() || fireStopFrom(stop)?.second != null)

/**
 * The dialog's text fields as settings, with the core's ranges checked up
 * front; null = a field is out of range. Commas count as decimal points.
 */
internal fun fireSettingsFrom(
    expenses: String,
    savings: String,
    swr: String,
    returnPct: String,
    volatility: String,
    birth: String,
    retire: String,
    currentYear: Int = LocalDate.now().year,
    inflation: String = "2",
    pension: String = "",
    pensionAge: String = "",
    endAge: String = "",
    stop: String = "",
    savingsIndexed: Boolean = true,
): FireSettings? {
    fun num(s: String) = TypedNumber.parse(s)?.takeIf { it.isFinite() }
    fun optNum(s: String): Result<Double?> =
        if (s.isBlank()) Result.success(null) else num(s)?.takeIf { it >= 0 }?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())
    fun optInt(s: String, range: IntRange): Result<Int?> =
        if (s.isBlank()) Result.success(null) else s.trim().toIntOrNull()?.takeIf { it in range }?.let { Result.success(it) } ?: Result.failure(IllegalArgumentException())
    val swrPct = num(swr)?.takeIf { it > 0 && it <= 20 } ?: return null
    val nominalPct = num(returnPct)?.takeIf { it in -10.0..25.0 } ?: return null
    val volatilityPct = num(volatility)?.takeIf { it in 0.0..60.0 } ?: return null
    val inflationPct = num(inflation)?.takeIf { it in -5.0..20.0 } ?: return null
    val (stopMonth, stopAge) = fireStopFrom(stop) ?: return null
    if (ageNeedsBirthYear(birth, pensionAge, endAge, stop)) return null
    return FireSettings(
        swrPct = swrPct,
        expensesMonthly = optNum(expenses).getOrElse { return null },
        savingsMonthly = optNum(savings).getOrElse { return null },
        returnPct = nominalPct,
        volatilityPct = volatilityPct,
        birthYear = optInt(birth, 1900..currentYear).getOrElse { return null },
        retireAge = optInt(retire, 30..100).getOrElse { return null },
        inflationPct = inflationPct,
        // A 0 pension is no pension.
        pensionMonthly = optNum(pension).getOrElse { return null }?.takeIf { it > 0.0 },
        pensionAge = optInt(pensionAge, 30..100).getOrElse { return null },
        endAge = optInt(endAge, 50..120).getOrElse { return null },
        stopMonth = stopMonth,
        stopAge = stopAge,
        savingsIndexed = savingsIndexed,
    )
}

private val stopIsoMonth = Regex("(\\d{4})-(\\d{1,2})")
private val stopLocalMonth = Regex("(\\d{1,2})[./](\\d{4})")

/**
 * The "stop saving at" field: empty = the FIRE month, a whole number = an
 * age (30-100), else a month as `2040-06`, `06/2040` or `6.2040` (years
 * 1900-2200). null = neither.
 */
internal fun fireStopFrom(text: String): Pair<YearMonth?, Int?>? {
    val t = text.trim()
    if (t.isEmpty()) return null to null
    t.toIntOrNull()?.let { age -> return if (age in 30..100) null to age else null }
    val (year, monthValue) = stopIsoMonth.matchEntire(t)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        ?: stopLocalMonth.matchEntire(t)?.let { it.groupValues[2].toInt() to it.groupValues[1].toInt() }
        ?: return null
    if (year !in 1900..2200 || monthValue !in 1..12) return null
    return YearMonth(year, monthValue) to null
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
