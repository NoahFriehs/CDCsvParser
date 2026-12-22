package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.graphics.Paint
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthBridge
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_bank_from
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_end
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_last12
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_market
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_no_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_no_sheet
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_other_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_put_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_sheet
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_spending
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_start
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_this_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_this_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_title
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import com.github.mikephil.charting.charts.CandleStickChart
import com.github.mikephil.charting.data.CandleData
import com.github.mikephil.charting.data.CandleDataSet
import com.github.mikephil.charting.data.CandleEntry
import org.jetbrains.compose.resources.stringResource

/** One bar of the waterfall: a total runs from 0, a step from the running sum before it. */
internal data class BridgeBar(val label: String, val from: Double, val to: Double, val total: Boolean)

/**
 * The waterfall of [b]: start, the known steps (income and spending only
 * with bank months, the sheet only when recorded at the start), other, end.
 * Each step starts where the one before ended, so the last ends at the end.
 */
internal fun bridgeBars(b: NetWorthBridge.Bridge, labels: BridgeLabels): List<BridgeBar> {
    val bars = mutableListOf(BridgeBar(labels.start, 0.0, b.startEur, total = true))
    var running = b.startEur
    fun step(label: String, eur: Double?) {
        if (eur == null) return
        bars += BridgeBar(label, running, running + eur, total = false)
        running += eur
    }
    step(labels.income, b.incomeEur)
    step(labels.spending, b.spendingEur)
    step(labels.market, b.marketEur)
    step(labels.sheet, b.sheetEur)
    step(labels.other, b.otherEur)
    bars += BridgeBar(labels.end, 0.0, b.endEur, total = true)
    return bars
}

internal data class BridgeLabels(
    val start: String,
    val income: String,
    val spending: String,
    val market: String,
    val sheet: String,
    val other: String,
    val end: String,
)

/** "What changed": a period's net-worth change as a waterfall, the steps listed under it. */
@Composable
internal fun NetWorthBridgeCard(bridges: List<NetWorthBridge.Bridge>) {
    if (bridges.isEmpty()) return
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val b = bridges.getOrElse(picked) { bridges.first() }
    val labels = BridgeLabels(
        start = stringResource(Res.string.networth_bridge_start),
        income = stringResource(Res.string.networth_bridge_income),
        spending = stringResource(Res.string.networth_bridge_spending),
        market = stringResource(Res.string.networth_bridge_market),
        sheet = stringResource(Res.string.networth_bridge_sheet),
        other = stringResource(Res.string.networth_bridge_other),
        end = stringResource(Res.string.networth_bridge_end),
    )
    fun money(eur: Double) = StringHelper.formatAmountToString(eur)
    val bars = bridgeBars(b, labels)
    TaxCard(stringResource(Res.string.networth_bridge_title)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            bridges.forEachIndexed { i, it ->
                FilterChip(selected = i == picked, onClick = { picked = i }, label = { Text(periodLabel(it.period)) })
            }
        }
        Text(
            DateFormats.day(b.from) + " – " + DateFormats.day(b.to),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        BridgeChart(
            bars = bars,
            upColor = toArgbInt(MaterialTheme.colorScheme.secondary),
            downColor = toArgbInt(MaterialTheme.colorScheme.error),
            totalColor = toArgbInt(MaterialTheme.colorScheme.primary),
            labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant),
            gridColor = toArgbInt(MaterialTheme.colorScheme.outlineVariant),
            a11yDescription = stringResource(Res.string.networth_bridge_a11y, money(b.startEur), money(b.endEur)),
        )
        bars.forEach { bar ->
            val eur = if (bar.total) bar.to else bar.to - bar.from
            TaxRow(bar.label, (if (!bar.total && eur > 0) "+" else "") + money(eur), warn = !bar.total && eur < 0)
        }
        // Only with bank data is the money put in a move: without it, it arrived from outside (Other).
        if (b.putInEur != 0.0 && b.incomeEur != null) TaxNote(stringResource(Res.string.networth_bridge_put_in, money(b.putInEur)))
        val bankFrom = b.bankFrom
        when {
            b.incomeEur == null -> TaxNote(stringResource(Res.string.networth_bridge_no_bank))
            bankFrom != null -> TaxNote(
                stringResource(Res.string.networth_bridge_bank_from, DateFormats.month(bankFrom)),
            )
        }
        if (b.sheetEur == null) TaxNote(stringResource(Res.string.networth_bridge_no_sheet))
        TaxNote(stringResource(Res.string.networth_bridge_other_hint))
    }
}

@Composable
private fun periodLabel(p: NetWorthBridge.Period): String = when (p.kind) {
    NetWorthBridge.Kind.LAST_12_MONTHS -> stringResource(Res.string.networth_bridge_last12)
    NetWorthBridge.Kind.THIS_YEAR -> stringResource(Res.string.networth_bridge_this_year)
    NetWorthBridge.Kind.THIS_MONTH -> stringResource(Res.string.networth_bridge_this_month)
    NetWorthBridge.Kind.YEAR -> p.year.toString()
}

@Composable
private fun BridgeChart(
    bars: List<BridgeBar>,
    upColor: Int,
    downColor: Int,
    totalColor: Int,
    labelColor: Int,
    gridColor: Int,
    a11yDescription: String,
) {
    val display by DisplayCurrency.state.collectAsState()
    val signature = bars.hashCode().toString() + "|" + display.code + display.perEur + "|" + upColor + downColor + totalColor + labelColor
    AndroidView(
        factory = { context ->
            CandleStickChart(context).apply {
                applyBridge(bars, upColor, downColor, totalColor, labelColor, gridColor)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyBridge(bars, upColor, downColor, totalColor, labelColor, gridColor)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier.fillMaxWidth().height(200.dp),
    )
}

// A waterfall as candles: a candle spans open..close at any sign, where a
// stacked bar's hidden base breaks once the net worth is negative.
private fun CandleStickChart.applyBridge(
    bars: List<BridgeBar>,
    upColor: Int,
    downColor: Int,
    totalColor: Int,
    labelColor: Int,
    gridColor: Int,
) {
    legend.isEnabled = false
    setScaleEnabled(false)
    setPinchZoom(false)
    isHighlightPerTapEnabled = false
    isHighlightPerDragEnabled = false
    xAxis.granularity = 1f
    applyMoneyAxes(labelColor, gridColor, xLabels = bars.size, yLabels = 5) { bars.getOrNull(it.toInt())?.label.orEmpty() }
    xAxis.axisMinimum = -0.5f
    xAxis.axisMaximum = bars.size - 0.5f
    fun entry(i: Int, bar: BridgeBar): CandleEntry {
        val from = DisplayCurrency.fromEur(bar.from).toFloat()
        val to = DisplayCurrency.fromEur(bar.to).toFloat()
        return CandleEntry(i.toFloat(), maxOf(from, to), minOf(from, to), from, to)
    }
    fun set(entries: List<CandleEntry>, up: Int, down: Int) = CandleDataSet(entries, "").apply {
        increasingColor = up
        decreasingColor = down
        increasingPaintStyle = Paint.Style.FILL
        decreasingPaintStyle = Paint.Style.FILL
        shadowColorSameAsCandle = true
        shadowWidth = 0f
        barSpace = 0.15f
        setDrawValues(false)
    }
    val totals = bars.mapIndexedNotNull { i, bar -> if (bar.total) entry(i, bar) else null }
    val steps = bars.mapIndexedNotNull { i, bar -> if (!bar.total) entry(i, bar) else null }
    val all = bars.flatMap { listOf(it.from, it.to) }.map { DisplayCurrency.fromEur(it) }
    // Some air above and below; 0 always in view (the totals start there).
    val top = maxOf(0.0, all.max())
    val bottom = minOf(0.0, all.min())
    val pad = maxOf(top - bottom, 1.0) * 0.05
    axisLeft.axisMinimum = (bottom - if (bottom < 0) pad else 0.0).toFloat()
    axisLeft.axisMaximum = (top + pad).toFloat()
    data = CandleData(listOfNotNull(
        set(totals, totalColor, totalColor),
        steps.takeIf { it.isNotEmpty() }?.let { set(it, upColor, downColor) },
    ))
    invalidate()
}
