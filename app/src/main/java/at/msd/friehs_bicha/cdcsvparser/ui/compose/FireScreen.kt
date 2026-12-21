package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.FireSource
import at.msd.friehs_bicha.cdcsvparser.app.networth.UnpricedResidue
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import java.text.NumberFormat
import java.time.YearMonth
import java.util.Locale

/** The FIRE month as the user reads it ("January 2037"). */
private fun monthText(month: YearMonth): String = monthTitle(month)

private fun percentText(fraction: Double): String =
    NumberFormat.getPercentInstance(Locale.getDefault()).apply { maximumFractionDigits = 0 }.format(fraction)

private fun money(eur: Double): String = StringHelper.formatAmountToString(eur, 0)

/** The status line under the progress: reached, the FIRE month, out of reach or no number. */
@Composable
private fun fireStatus(fire: FireOverview): String = when {
    fire.fireNumberEur == null -> stringResource(R.string.fire_card_setup)
    fire.months == 0 -> stringResource(R.string.fire_reached)
    fire.fireMonth != null -> stringResource(R.string.fire_in, monthText(fire.fireMonth))
    else -> stringResource(R.string.fire_out_of_reach)
}

/** The Net worth tab's FIRE card: progress to the FIRE number; a tap opens the FIRE screen. */
@Composable
fun FireSummaryCard(fire: FireOverview, onClick: () -> Unit) {
    Card(
        shape = CardCorners,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.fire_card_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val number = fire.fireNumberEur
            if (number != null) {
                FireProgressBar(fire.progress ?: 0.0)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(R.string.fire_card_progress, money(fire.investableEur), money(number)),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Text(
                fireStatus(fire),
                style = MaterialTheme.typography.bodyMedium,
                color = if (fire.months == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FireProgressBar(progress: Double) {
    // A display clamp: the core's progress is unclamped.
    LinearProgressIndicator(
        progress = { progress.coerceIn(0.0, 1.0).toFloat() },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = MaterialTheme.colorScheme.primary,
    )
}

/** The FIRE screen: where you stand, the inputs, Coast FIRE, the projection and its odds. */
@Composable
fun FireScreen(
    fire: FireOverview?,
    onSave: suspend (FireSettings?) -> Boolean,
    residue: UnpricedResidue.Residue = UnpricedResidue.EMPTY,
) {
    var editing by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (fire == null) {
            Text(
                stringResource(R.string.networth_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        var nominal by remember { mutableStateOf(false) }
        val shown = remember(fire, nominal) { fire.shown(YearMonth.now(), nominal) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !nominal, onClick = { nominal = false }, label = { Text(stringResource(R.string.fire_show_today)) })
            FilterChip(selected = nominal, onClick = { nominal = true }, label = { Text(stringResource(R.string.fire_show_nominal)) })
        }
        HeaderCard(fire, shown)
        UnpricedResidueNote(residue)
        InputsCard(fire, shown, onEdit = { editing = true })
        CoastCard(fire)
        fire.withdrawal?.let { AfterFireCard(it, shown) }
        if (fire.projection.isNotEmpty()) ProjectionCard(fire, nominal)
        Text(
            stringResource(R.string.fire_footnote),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (editing && fire != null) {
        FireDialog(initial = fire.settings, onDismiss = { editing = false }, onSave = onSave)
    }
}

@Composable
private fun ValueRow(label: String, value: String, note: String? = null, emphasized: Boolean = false) {
    Row(verticalAlignment = Alignment.Top) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            note?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (emphasized) FontWeight.Bold else null,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/** The month note of a figure in future euros; null = today's euros. */
@Composable
private fun eurosOf(figure: FireOverview.Dated?): String? =
    figure?.month?.let { stringResource(R.string.fire_in_euros_of, monthText(it)) }

@Composable
private fun HeaderCard(fire: FireOverview, shown: FireOverview.Shown) {
    TitledCard(null) {
        ValueRow(stringResource(R.string.fire_investable), money(fire.investableEur))
        val number = shown.fireNumber
        if (number == null) {
            Text(
                stringResource(R.string.fire_no_number),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@TitledCard
        }
        ValueRow(stringResource(R.string.fire_number), money(number.eur), note = eurosOf(number))
        Spacer(Modifier.height(4.dp))
        FireProgressBar(fire.progress ?: 0.0)
        Row {
            Text(
                stringResource(R.string.fire_percent_reached, percentText(fire.progress ?: 0.0)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            val months = fire.months
            if (months != null && months > 0) {
                Text(
                    stringResource(R.string.fire_time_left, months / 12, months % 12),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            fireStatus(fire),
            style = MaterialTheme.typography.titleMedium,
            color = if (fire.months == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun InputsCard(fire: FireOverview, shown: FireOverview.Shown, onEdit: () -> Unit) {
    val s = fire.settings
    val notSet = stringResource(R.string.fire_not_set)
    TitledCard(stringResource(R.string.fire_inputs_title)) {
        ValueRow(
            stringResource(R.string.fire_expenses),
            shown.expensesYear?.let { money(it.eur) } ?: notSet,
            listOfNotNull(when (fire.expensesSource) {
                FireSource.AUTO -> pluralStringResource(R.plurals.fire_expenses_auto, fire.expenseMonths, fire.expenseMonths)
                FireSource.MEASURED -> stringResource(R.string.fire_expenses_measured)
                FireSource.MANUAL -> stringResource(R.string.fire_manual)
                // Spending exists but spans too few months for a year.
                FireSource.NONE -> if (fire.expenseMonths > 0) {
                    pluralStringResource(R.plurals.fire_expenses_short, fire.expenseMonths, fire.expenseMonths)
                } else {
                    null
                }
            }, eurosOf(shown.expensesYear)).joinToString(" · ").ifEmpty { null },
        )
        ValueRow(
            stringResource(R.string.fire_savings),
            money(fire.savingsMonthEur ?: 0.0),
            when (fire.savingsSource) {
                FireSource.AUTO -> stringResource(R.string.fire_savings_auto)
                FireSource.MEASURED -> stringResource(R.string.fire_savings_measured)
                FireSource.MANUAL -> stringResource(R.string.fire_manual)
                FireSource.NONE -> stringResource(R.string.fire_savings_none)
            },
        )
        ValueRow(
            stringResource(R.string.fire_savings_growth),
            stringResource(if (s.savingsIndexed) R.string.fire_savings_indexed else R.string.fire_savings_flat),
        )
        ValueRow(stringResource(R.string.fire_swr), percentOf(s.swrPct))
        ValueRow(stringResource(R.string.fire_return), percentOf(s.returnPct))
        ValueRow(stringResource(R.string.fire_inflation), percentOf(s.inflationPct))
        ValueRow(stringResource(R.string.fire_volatility), percentOf(s.volatilityPct))
        ValueRow(
            stringResource(R.string.fire_age),
            if (fire.coast != null) "${fire.coast.age} / ${fire.coast.retireAge}" else notSet,
        )
        ValueRow(
            stringResource(R.string.fire_stop),
            when {
                s.stopMonth != null -> monthText(s.stopMonth)
                s.stopAge != null -> stringResource(R.string.fire_stop_age, s.stopAge)
                else -> stringResource(R.string.fire_stop_fire_date)
            },
        )
        ValueRow(
            stringResource(R.string.fire_pension),
            shown.pension?.let { money(it.eur) } ?: notSet,
            shown.pension?.let {
                // In future euros the month note replaces the "today's euros" part.
                eurosOf(it) ?: if (s.pensionAge != null) {
                    stringResource(R.string.fire_pension_from_age, s.pensionAge)
                } else {
                    stringResource(R.string.fire_pension_from_stop)
                }
            },
        )
        ValueRow(
            stringResource(R.string.fire_end_age),
            s.endAge?.toString() ?: if (s.birthYear != null) "100" else stringResource(R.string.fire_end_default),
        )
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onEdit, modifier = Modifier.a11yTarget()) { Text(stringResource(R.string.fire_edit)) }
        }
    }
}

private fun percentOf(pct: Double): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply { maximumFractionDigits = 2 }.format(pct) + " %"

@Composable
private fun CoastCard(fire: FireOverview) {
    if (fire.fireNumberEur == null) return
    TitledCard(stringResource(R.string.fire_coast_title)) {
        val coast = fire.coast
        val text = when {
            coast == null -> stringResource(R.string.fire_coast_hint)
            coast.reached -> stringResource(R.string.fire_coast_reached, money(fire.investableEur), coast.retireAge)
            else -> stringResource(
                R.string.fire_coast_to_go,
                money(coast.numberEur),
                coast.retireAge,
                money(coast.numberEur - fire.investableEur),
            )
        }
        Text(text, style = MaterialTheme.typography.bodyMedium)
        val coastDate = fire.coastDate
        if (coast != null && coastDate != null) {
            ValueRow(
                stringResource(R.string.fire_coast_date),
                when (coastDate) {
                    FireOverview.CoastDate.Now -> stringResource(R.string.fire_coast_date_now)
                    is FireOverview.CoastDate.At -> monthText(coastDate.month)
                    FireOverview.CoastDate.Never -> stringResource(R.string.fire_coast_date_never, coast.retireAge)
                },
                note = stringResource(R.string.fire_coast_date_note, coast.retireAge),
            )
        }
        val needed = coast?.monthlyNeededEur
        if (coast != null && needed != null && !coast.reached) {
            // The age stays in the note line: next to the amount it read as part of it.
            ValueRow(
                stringResource(R.string.fire_coast_monthly),
                money(needed),
                note = stringResource(R.string.fire_coast_monthly_note, coast.retireAge),
                emphasized = true,
            )
        }
    }
}

/** The phase after the saving stops: when, how much is drawn, how long it lasts and how often. */
@Composable
private fun AfterFireCard(w: FireOverview.Withdrawal, shown: FireOverview.Shown) {
    TitledCard(stringResource(R.string.fire_after_title)) {
        ValueRow(stringResource(R.string.fire_stop), monthText(w.start))
        ValueRow(
            stringResource(R.string.fire_after_withdraw),
            money(shown.withdrawYear?.eur ?: w.withdrawYearEur),
            note = listOfNotNull(stringResource(R.string.fire_after_withdraw_note), eurosOf(shown.withdrawYear)).joinToString(" · "),
        )
        w.pensionFrom?.let { ValueRow(stringResource(R.string.fire_after_pension), monthText(it)) }
        ValueRow(
            stringResource(R.string.fire_after_lasts),
            if (w.lastsMonths == null || w.depletion == null) {
                stringResource(R.string.fire_after_lasts_forever, monthText(w.end))
            } else {
                stringResource(R.string.fire_after_lasts_until, monthText(w.depletion))
            },
            note = w.lastsMonths?.let { stringResource(R.string.fire_time_left, it / 12, it % 12) },
            emphasized = true,
        )
        ValueRow(stringResource(R.string.fire_after_success, monthText(w.end)), percentText(w.successShare))
    }
}

@Composable
private fun ProjectionCard(fire: FireOverview, nominal: Boolean) {
    TitledCard(stringResource(R.string.fire_chart_title)) {
        val series = remember(fire, nominal) { fireChartSeries(fire, YearMonth.now(), nominal) }
        FireChart(
            series = series,
            lineColor = toArgbInt(MaterialTheme.colorScheme.primary),
            bandColor = toArgbInt(MaterialTheme.colorScheme.primaryContainer),
            afterLineColor = toArgbInt(MaterialTheme.colorScheme.secondary),
            afterBandColor = toArgbInt(MaterialTheme.colorScheme.secondaryContainer),
            backgroundColor = toArgbInt(MaterialTheme.colorScheme.surfaceContainerHighest),
            targetColor = toArgbInt(MaterialTheme.colorScheme.tertiary),
            labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant),
            a11yDescription = stringResource(R.string.fire_chart_a11y),
        )
        Text(
            stringResource(R.string.fire_chart_caption),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (nominal) {
            Text(
                stringResource(R.string.fire_nominal_note, percentOf(fire.settings.inflationPct)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (fire.fireNumberEur != null) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(R.string.fire_chance_title), style = MaterialTheme.typography.titleSmall)
            listOf(5, 10, 20, 30).forEach { years ->
                fire.probabilityWithin(years)?.let { p ->
                    ValueRow(pluralStringResource(R.plurals.fire_chance_within, years, years), percentText(p))
                }
            }
        }
    }
}
