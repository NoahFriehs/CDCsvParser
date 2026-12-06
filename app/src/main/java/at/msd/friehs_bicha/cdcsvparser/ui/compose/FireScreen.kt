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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.app.FireSettings
import at.msd.friehs_bicha.cdcsvparser.app.FireSource
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.LimitLine
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The FIRE month as the user reads it ("January 2037"). */
private fun monthText(month: YearMonth): String =
    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))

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
fun FireScreen(fire: FireOverview?, onSave: suspend (FireSettings?) -> Boolean) {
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
        HeaderCard(fire)
        InputsCard(fire, onEdit = { editing = true })
        CoastCard(fire)
        if (fire.projection.isNotEmpty()) ProjectionCard(fire)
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
private fun FireCard(title: String? = null, content: @Composable () -> Unit) {
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            title?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            content()
        }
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

@Composable
private fun HeaderCard(fire: FireOverview) {
    FireCard {
        ValueRow(stringResource(R.string.fire_investable), money(fire.investableEur))
        val number = fire.fireNumberEur
        if (number == null) {
            Text(
                stringResource(R.string.fire_no_number),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@FireCard
        }
        ValueRow(stringResource(R.string.fire_number), money(number))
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
private fun InputsCard(fire: FireOverview, onEdit: () -> Unit) {
    val s = fire.settings
    val notSet = stringResource(R.string.fire_not_set)
    FireCard(stringResource(R.string.fire_inputs_title)) {
        ValueRow(
            stringResource(R.string.fire_expenses),
            fire.expensesYearEur?.let { money(it) } ?: notSet,
            when (fire.expensesSource) {
                FireSource.AUTO -> pluralStringResource(R.plurals.fire_expenses_auto, fire.expenseMonths, fire.expenseMonths)
                FireSource.MANUAL -> stringResource(R.string.fire_manual)
                // Card spending exists but spans too few months for a year.
                FireSource.NONE -> if (fire.expenseMonths > 0) {
                    pluralStringResource(R.plurals.fire_expenses_short, fire.expenseMonths, fire.expenseMonths)
                } else {
                    null
                }
            },
        )
        ValueRow(
            stringResource(R.string.fire_savings),
            money(fire.savingsMonthEur ?: 0.0),
            when (fire.savingsSource) {
                FireSource.AUTO -> stringResource(R.string.fire_savings_auto)
                FireSource.MANUAL -> stringResource(R.string.fire_manual)
                FireSource.NONE -> stringResource(R.string.fire_savings_none)
            },
        )
        ValueRow(stringResource(R.string.fire_swr), percentOf(s.swrPct))
        ValueRow(stringResource(R.string.fire_return), percentOf(s.realReturnPct))
        ValueRow(stringResource(R.string.fire_volatility), percentOf(s.volatilityPct))
        ValueRow(
            stringResource(R.string.fire_age),
            if (fire.coast != null) "${fire.coast.age} / ${fire.coast.retireAge}" else notSet,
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
    FireCard(stringResource(R.string.fire_coast_title)) {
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

@Composable
private fun ProjectionCard(fire: FireOverview) {
    FireCard(stringResource(R.string.fire_chart_title)) {
        FireChart(
            series = fireChartSeries(fire, YearMonth.now()),
            lineColor = toArgbInt(MaterialTheme.colorScheme.primary),
            bandColor = toArgbInt(MaterialTheme.colorScheme.primaryContainer),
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

/** The chart's lines on one month axis (x = months since [FireChartSeries.start]), in EUR. */
internal data class FireChartSeries(
    val start: YearMonth,
    val history: List<Pair<Float, Double>>,
    val expected: List<Pair<Float, Double>>,
    val p10: List<Pair<Float, Double>>,
    val p50: List<Pair<Float, Double>>,
    val p90: List<Pair<Float, Double>>,
    val target: Double?,
)

/**
 * Maps the core's lines onto one month axis: the history at its months, the
 * projection from [now] (today's investable value) at yearly steps.
 */
internal fun fireChartSeries(fire: FireOverview, now: YearMonth): FireChartSeries {
    val start = fire.history.firstOrNull()?.first?.takeIf { it < now } ?: now
    fun x(month: YearMonth): Float = (month.year * 12L + month.monthValue - (start.year * 12L + start.monthValue)).toFloat()
    val origin = x(now) to fire.investableEur
    fun line(pick: (FireOverview.ProjectionYear) -> Double) =
        listOf(origin) + fire.projection.map { x(now.plusYears(it.year.toLong())) to pick(it) }
    return FireChartSeries(
        start = start,
        history = fire.history.map { (m, v) -> x(m) to v },
        expected = line { it.deterministicEur },
        p10 = line { it.p10Eur },
        p50 = line { it.p50Eur },
        p90 = line { it.p90Eur },
        target = fire.fireNumberEur,
    )
}

@Composable
private fun FireChart(
    series: FireChartSeries,
    lineColor: Int,
    bandColor: Int,
    backgroundColor: Int,
    targetColor: Int,
    labelColor: Int,
    a11yDescription: String,
) {
    val display by DisplayCurrency.state.collectAsState()
    val signature = series.hashCode().toString() + "|" + display.code + display.perEur + "|" + lineColor + "|" + bandColor + "|" + backgroundColor
    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                applyFire(series, lineColor, bandColor, backgroundColor, targetColor, labelColor)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyFire(series, lineColor, bandColor, backgroundColor, targetColor, labelColor)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier.fillMaxWidth().height(220.dp),
    )
}

private fun LineChart.applyFire(
    series: FireChartSeries,
    lineColor: Int,
    bandColor: Int,
    backgroundColor: Int,
    targetColor: Int,
    labelColor: Int,
) {
    description.isEnabled = false
    legend.isEnabled = false
    axisRight.isEnabled = false
    setScaleEnabled(false)
    setPinchZoom(false)
    isHighlightPerTapEnabled = false
    isHighlightPerDragEnabled = false
    setNoDataTextColor(labelColor)
    // The card's colour, so the band's lower cover blends in.
    setBackgroundColor(backgroundColor)

    val locale = Locale.getDefault()
    xAxis.position = XAxis.XAxisPosition.BOTTOM
    xAxis.setDrawGridLines(false)
    xAxis.setDrawAxisLine(false)
    xAxis.textColor = labelColor
    xAxis.granularity = 12f
    xAxis.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = series.start.plusMonths(value.toLong()).year.toString()
    }
    // No horizontal grid: the band's lower cover would cut it.
    axisLeft.setDrawGridLines(false)
    axisLeft.setDrawAxisLine(false)
    axisLeft.textColor = labelColor
    axisLeft.setLabelCount(5, false)
    axisLeft.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = compactEuro(value.toDouble(), locale, DisplayCurrency.symbol)
    }

    fun shown(points: List<Pair<Float, Double>>) = points.map { (x, eur) -> Entry(x, DisplayCurrency.fromEur(eur).toFloat()) }
    val target = series.target?.let { DisplayCurrency.fromEur(it) }
    val all = (series.history + series.expected + series.p10 + series.p90).map { DisplayCurrency.fromEur(it.second) }
    val bottom = minOf(0.0, all.minOrNull() ?: 0.0)
    axisLeft.axisMinimum = bottom.toFloat()
    axisLeft.axisMaximum = (maxOf(all.maxOrNull() ?: 0.0, target ?: 0.0) * 1.08).toFloat().coerceAtLeast(1f)
    axisLeft.removeAllLimitLines()
    if (target != null) {
        axisLeft.addLimitLine(LimitLine(target.toFloat()).apply {
            this.lineColor = targetColor
            lineWidth = 1.5f
            enableDashedLine(10f, 6f, 0f)
        })
    }

    // The 10-90 % band: the p90 area in the band colour, then the p10 area in
    // the background colour over it (the library fills down to the axis only).
    fun area(points: List<Pair<Float, Double>>, color: Int) = LineDataSet(shown(points), "").apply {
        setDrawValues(false)
        setDrawCircles(false)
        this.color = color
        lineWidth = 0f
        setDrawFilled(true)
        fillColor = color
        fillAlpha = 255
        setFillFormatter { _, _ -> bottom.toFloat() }
    }
    fun line(points: List<Pair<Float, Double>>, width: Float, alpha: Int = 255) = LineDataSet(shown(points), "").apply {
        setDrawValues(false)
        setDrawCircles(false)
        this.lineWidth = width
        setColor(lineColor, alpha)
    }
    val sets = buildList {
        add(area(series.p90, bandColor))
        add(area(series.p10, backgroundColor))
        add(line(series.p50, 1f, 140))
        if (series.history.isNotEmpty()) add(line(series.history, 2f))
        add(line(series.expected, 2f))
    }
    data = LineData(sets)
    extraBottomOffset = 4f
    invalidate()
}

@Composable
private fun FireDialog(initial: FireSettings, onDismiss: () -> Unit, onSave: suspend (FireSettings?) -> Boolean) {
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
    fun num(s: String) = s.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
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
