package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.FireSource
import at.msd.friehs_bicha.cdcsvparser.app.networth.UnpricedResidue
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_lasts
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_lasts_forever
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_lasts_until
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_pension
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_success
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_withdraw
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_after_withdraw_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_age
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_age_unused
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_card_progress
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_card_setup
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_card_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_chance_keep_saving
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_chance_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_chance_within
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_chart_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_chart_caption
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_chart_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_date_never
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_date_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_date_now
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_monthly
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_monthly_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_reached
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_coast_to_go
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_edit
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_end_age
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_end_default
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_expenses
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_expenses_auto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_expenses_measured
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_expenses_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_footnote
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_if_you_keep_saving
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_in_euros_of
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_in_todays_euros
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_inflation
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_inputs_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_investable
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_manual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_no_number
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_nominal_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_not_set
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_number
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_out_of_reach
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_pension
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_pension_from_age
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_pension_from_stop
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_percent_reached
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_reached
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_return
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_savings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_savings_auto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_savings_flat
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_savings_growth
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_savings_indexed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_savings_measured
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_savings_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_show_nominal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_show_today
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_stop
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_stop_age
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_stop_fire_date
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_swr
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_time_left
import at.msd.friehs_bicha.cdcsvparser.shared.resources.fire_volatility
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_empty
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardColumns
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.TitledCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.sectionCardColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.importing.number
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The FIRE month as the user reads it ("January 2037"). */
private fun monthText(month: YearMonth): String = monthTitle(month)

/** 0.998 is no certainty and no goal reached: rounded it would read "100 %". */
private fun percentText(fraction: Double): String =
    Fmt.percent(if (fraction < 1.0) fraction.coerceAtMost(0.99) else fraction)

private fun money(eur: Double): String = StringHelper.formatAmountToString(eur, 0)

/** The status line under the progress: reached, the FIRE month, out of reach or no number. */
@Composable
private fun fireStatus(fire: FireOverview): String {
    val fireMonth = fire.fireMonth
    return when {
        fire.fireNumberEur == null -> stringResource(Res.string.fire_card_setup)
        fire.months == 0 -> stringResource(Res.string.fire_reached)
        fireMonth != null -> stringResource(Res.string.fire_in, monthText(fireMonth))
        else -> stringResource(Res.string.fire_out_of_reach)
    }
}

/** The Net worth tab's FIRE card: progress to the FIRE number; a tap opens the FIRE screen. */
@Composable
fun FireSummaryCard(fire: FireOverview, onClick: () -> Unit) {
    Card(
        shape = CardCorners,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.fillMaxWidth().clip(CardCorners).clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(Res.string.fire_card_title), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            val number = fire.fireNumberEur
            if (number != null) {
                FireProgressBar(fire.progress ?: 0.0)
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(Res.string.fire_card_progress, money(fire.investableEur), money(number)),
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
    onSave: suspend (FireSettings?) -> Boolean?,
    residue: UnpricedResidue.Residue = UnpricedResidue.EMPTY,
) {
    var editing by remember { mutableStateOf(false) }
    // Above the null check: a reload must not flip the choice back to today's euros.
    var nominal by rememberSaveable { mutableStateOf(false) }
    CardColumns(
        modifier = Modifier
            .fillMaxSize()
            .pcVerticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 16.dp),
        spacing = 16.dp,
    ) {
        if (fire == null) {
            Text(
                stringResource(Res.string.networth_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@CardColumns
        }
        val shown = remember(fire, nominal) { fire.shown(YearMonth.now(), nominal) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !nominal, onClick = { nominal = false }, label = { Text(stringResource(Res.string.fire_show_today)) })
            FilterChip(selected = nominal, onClick = { nominal = true }, label = { Text(stringResource(Res.string.fire_show_nominal)) })
        }
        HeaderCard(fire, shown, nominal)
        UnpricedResidueNote(residue)
        InputsCard(fire, shown, nominal, onEdit = { editing = true })
        CoastCard(fire, nominal)
        fire.withdrawal?.let { AfterFireCard(it, shown, nominal) }
        // The chart keeps the full width.
        if (fire.projection.isNotEmpty()) Box { ProjectionCard(fire, nominal) }
        Text(
            stringResource(Res.string.fire_footnote),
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
            textAlign = TextAlign.End,
            modifier = Modifier.rowValue().padding(start = 12.dp),
        )
    }
}

/**
 * Which euros a figure of the future view is in: those of its month, or
 * today's when it has none (never silently); null = the today view.
 */
@Composable
private fun eurosOf(figure: FireOverview.Dated?, nominal: Boolean): String? = when {
    figure == null || !nominal -> null
    figure.month != null -> stringResource(Res.string.fire_in_euros_of, monthText(figure.month))
    else -> stringResource(Res.string.fire_in_todays_euros)
}

@Composable
private fun HeaderCard(fire: FireOverview, shown: FireOverview.Shown, nominal: Boolean) {
    TitledCard(null) {
        ValueRow(stringResource(Res.string.fire_investable), money(fire.investableEur))
        val number = shown.fireNumber
        if (number == null) {
            Text(
                stringResource(Res.string.fire_no_number),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@TitledCard
        }
        ValueRow(stringResource(Res.string.fire_number), money(number.eur), note = eurosOf(number, nominal))
        Spacer(Modifier.height(4.dp))
        FireProgressBar(fire.progress ?: 0.0)
        Row {
            Text(
                stringResource(Res.string.fire_percent_reached, percentText(fire.progress ?: 0.0)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            val months = fire.months
            if (months != null && months > 0) {
                Text(
                    stringResource(Res.string.fire_time_left, months / 12, months % 12),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rowValue(),
                )
            }
        }
        val status = fireStatus(fire)
        Text(
            if (fire.stopsBeforeFire) status + " · " + stringResource(Res.string.fire_if_you_keep_saving) else status,
            style = MaterialTheme.typography.titleMedium,
            color = if (fire.months == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun InputsCard(fire: FireOverview, shown: FireOverview.Shown, nominal: Boolean, onEdit: () -> Unit) {
    val s = fire.settings
    val notSet = stringResource(Res.string.fire_not_set)
    // Settings stored by an older dialog: the model cannot use an age without the birth year.
    val unplaced = if (s.birthYear == null) " (" + stringResource(Res.string.fire_age_unused) + ")" else ""
    TitledCard(stringResource(Res.string.fire_inputs_title)) {
        ValueRow(
            stringResource(Res.string.fire_expenses),
            shown.expensesYear?.let { money(it.eur) } ?: notSet,
            listOfNotNull(when (fire.expensesSource) {
                FireSource.AUTO -> pluralStringResource(Res.plurals.fire_expenses_auto, fire.expenseMonths, fire.expenseMonths)
                FireSource.MEASURED -> stringResource(Res.string.fire_expenses_measured)
                FireSource.MANUAL -> stringResource(Res.string.fire_manual)
                // Spending exists but spans too few months for a year.
                FireSource.NONE -> if (fire.expenseMonths > 0) {
                    pluralStringResource(Res.plurals.fire_expenses_short, fire.expenseMonths, fire.expenseMonths)
                } else {
                    null
                }
            }, eurosOf(shown.expensesYear, nominal)).joinToString(" · ").ifEmpty { null },
        )
        ValueRow(
            stringResource(Res.string.fire_savings),
            money(shown.savingsMonth?.eur ?: 0.0),
            // A flat saving is the same euros in every month: no month to name.
            listOfNotNull(when (fire.savingsSource) {
                FireSource.AUTO -> stringResource(Res.string.fire_savings_auto)
                FireSource.MEASURED -> stringResource(Res.string.fire_savings_measured)
                FireSource.MANUAL -> stringResource(Res.string.fire_manual)
                FireSource.NONE -> stringResource(Res.string.fire_savings_none)
            }, if (s.savingsIndexed) eurosOf(shown.savingsMonth, nominal) else null).joinToString(" · "),
        )
        ValueRow(
            stringResource(Res.string.fire_savings_growth),
            stringResource(if (s.savingsIndexed) Res.string.fire_savings_indexed else Res.string.fire_savings_flat),
        )
        ValueRow(stringResource(Res.string.fire_swr), percentOf(s.swrPct))
        ValueRow(stringResource(Res.string.fire_return), percentOf(s.returnPct))
        ValueRow(stringResource(Res.string.fire_inflation), percentOf(s.inflationPct))
        ValueRow(stringResource(Res.string.fire_volatility), percentOf(s.volatilityPct))
        ValueRow(
            stringResource(Res.string.fire_age),
            // The entered ones: Coast FIRE is missing without a FIRE number, the ages are stored all the same.
            fire.coast?.let { "${it.age} / ${it.retireAge}" }
                ?: listOf(s.birthYear?.let { LocalDate.now().year - it }, s.retireAge).takeIf { ages -> ages.any { it != null } }
                    ?.joinToString(" / ") { it?.toString() ?: "–" }
                ?: notSet,
        )
        ValueRow(
            stringResource(Res.string.fire_stop),
            s.stopMonth?.let { monthText(it) }
                ?: s.stopAge?.let { stringResource(Res.string.fire_stop_age, it) + unplaced }
                ?: stringResource(Res.string.fire_stop_fire_date),
        )
        ValueRow(
            stringResource(Res.string.fire_pension),
            shown.pension?.let { money(it.eur) } ?: notSet,
            shown.pension?.let {
                // In future euros the month note replaces the "today's euros" part.
                eurosOf(it, nominal)
                    ?: s.pensionAge?.let { age -> stringResource(Res.string.fire_pension_from_age, age) + unplaced }
                    ?: stringResource(Res.string.fire_pension_from_stop)
            },
        )
        ValueRow(
            stringResource(Res.string.fire_end_age),
            s.endAge?.let { it.toString() + unplaced } ?: if (s.birthYear != null) "100" else stringResource(Res.string.fire_end_default),
        )
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onEdit, modifier = Modifier.a11yTarget()) { Text(stringResource(Res.string.fire_edit)) }
        }
    }
}

private fun percentOf(pct: Double): String =
    Fmt.number(pct, 0, 2) + " %"

@Composable
private fun CoastCard(fire: FireOverview, nominal: Boolean) {
    if (fire.fireNumberEur == null) return
    TitledCard(stringResource(Res.string.fire_coast_title)) {
        val coast = fire.coast
        val text = when {
            coast == null -> stringResource(Res.string.fire_coast_hint)
            coast.reached -> stringResource(Res.string.fire_coast_reached, money(fire.investableEur), coast.retireAge)
            else -> stringResource(
                Res.string.fire_coast_to_go,
                money(coast.numberEur),
                coast.retireAge,
                money(coast.numberEur - fire.investableEur),
            )
        }
        Text(text, style = MaterialTheme.typography.bodyMedium)
        // Every amount here is a present value, also in the view of future euros.
        if (nominal && coast != null) {
            Text(
                stringResource(Res.string.fire_in_todays_euros),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val coastDate = fire.coastDate
        if (coast != null && coastDate != null) {
            ValueRow(
                stringResource(Res.string.fire_coast_date),
                when (coastDate) {
                    FireOverview.CoastDate.Now -> stringResource(Res.string.fire_coast_date_now)
                    is FireOverview.CoastDate.At -> monthText(coastDate.month)
                    FireOverview.CoastDate.Never -> stringResource(Res.string.fire_coast_date_never, coast.retireAge)
                },
                note = stringResource(Res.string.fire_coast_date_note, coast.retireAge),
            )
        }
        val needed = coast?.monthlyNeededEur
        if (coast != null && needed != null && !coast.reached) {
            // The age stays in the note line: next to the amount it read as part of it.
            ValueRow(
                stringResource(Res.string.fire_coast_monthly),
                money(needed),
                note = listOfNotNull(
                    stringResource(Res.string.fire_coast_monthly_note, coast.retireAge),
                    if (nominal) stringResource(Res.string.fire_in_todays_euros) else null,
                ).joinToString(" · "),
                emphasized = true,
            )
        }
    }
}

/** The phase after the saving stops: when, how much is drawn, how long it lasts and how often. */
@Composable
private fun AfterFireCard(w: FireOverview.Withdrawal, shown: FireOverview.Shown, nominal: Boolean) {
    TitledCard(stringResource(Res.string.fire_after_title)) {
        ValueRow(stringResource(Res.string.fire_stop), monthText(w.start))
        ValueRow(
            stringResource(Res.string.fire_after_withdraw),
            money(shown.withdrawYear?.eur ?: w.withdrawYearEur),
            note = listOfNotNull(stringResource(Res.string.fire_after_withdraw_note), eurosOf(shown.withdrawYear, nominal)).joinToString(" · "),
        )
        w.pensionFrom?.let { ValueRow(stringResource(Res.string.fire_after_pension), monthText(it)) }
        ValueRow(
            stringResource(Res.string.fire_after_lasts),
            w.depletion?.takeIf { w.lastsMonths != null }
                ?.let { stringResource(Res.string.fire_after_lasts_until, monthText(it)) }
                ?: stringResource(Res.string.fire_after_lasts_forever, monthText(w.end)),
            note = w.lastsMonths?.let { stringResource(Res.string.fire_time_left, it / 12, it % 12) },
            emphasized = true,
        )
        ValueRow(stringResource(Res.string.fire_after_success, monthText(w.end)), percentText(w.successShare))
    }
}

@Composable
fun ProjectionCard(fire: FireOverview, nominal: Boolean, now: YearMonth = YearMonth.now()) {
    TitledCard(stringResource(Res.string.fire_chart_title)) {
        val series = remember(fire, nominal, now) { fireChartSeries(fire, now, nominal) }
        FireChart(
            series = series,
            lineColor = MaterialTheme.colorScheme.primary,
            bandColor = MaterialTheme.colorScheme.primaryContainer,
            afterLineColor = MaterialTheme.colorScheme.secondary,
            afterBandColor = MaterialTheme.colorScheme.secondaryContainer,
            backgroundColor = sectionCardColor(),
            targetColor = MaterialTheme.colorScheme.tertiary,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            a11yDescription = stringResource(Res.string.fire_chart_a11y),
        )
        Text(
            stringResource(Res.string.fire_chart_caption),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (nominal) {
            Text(
                stringResource(Res.string.fire_nominal_note, percentOf(fire.settings.inflationPct)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (fire.fireNumberEur != null) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(Res.string.fire_chance_title), style = MaterialTheme.typography.titleSmall)
            fire.withdrawal?.takeIf { fire.stopsBeforeFire }?.let {
                Text(
                    stringResource(Res.string.fire_chance_keep_saving, monthText(it.start)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            listOf(5, 10, 20, 30).forEach { years ->
                fire.probabilityWithin(years)?.let { p ->
                    ValueRow(pluralStringResource(Res.plurals.fire_chance_within, years, years), percentText(p))
                }
            }
        }
    }
}
