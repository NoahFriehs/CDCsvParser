package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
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
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_taken_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_this_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_this_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_bridge_title
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.FixedChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.XProbe
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.YRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.amountText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberIndexBottomAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberMoneyStartAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcHover
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.BAR_GAP
import at.msd.friehs_bicha.cdcsvparser.ui.compose.spending.BAR_WIDTH
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxCard
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.eur
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import com.patrykandpatrick.vico.compose.cartesian.data.CandlestickCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.layer.CandlestickCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberCandlestickCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.LineComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import kotlin.math.abs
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
fun NetWorthBridgeCard(bridges: List<NetWorthBridge.Bridge>) {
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
            upColor = MaterialTheme.colorScheme.secondary,
            downColor = MaterialTheme.colorScheme.error,
            totalColor = MaterialTheme.colorScheme.primary,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            gridColor = MaterialTheme.colorScheme.outlineVariant,
            a11yDescription = stringResource(Res.string.networth_bridge_a11y, money(b.startEur), money(b.endEur)),
        )
        bars.forEach { bar ->
            val eur = if (bar.total) bar.to else bar.to - bar.from
            TaxRow(bar.label, (if (!bar.total && eur > 0) "+" else "") + money(eur), warn = !bar.total && eur < 0)
        }
        // Only with bank data is the money put in a move: without it, it arrived from outside (Other).
        if (b.putInEur != 0.0 && b.incomeEur != null) TaxNote(
            stringResource(if (b.putInEur > 0.0) Res.string.networth_bridge_put_in else Res.string.networth_bridge_taken_out, money(abs(b.putInEur))),
        )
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
    upColor: Color,
    downColor: Color,
    totalColor: Color,
    labelColor: Color,
    gridColor: Color,
    a11yDescription: String,
) {
    if (bars.isEmpty()) return
    val display by DisplayCurrency.state.collectAsState()
    val shown = remember(bars, display.chartKey) {
        bars.map { DisplayCurrency.fromEur(it.from) to DisplayCurrency.fromEur(it.to) }
    }
    val all = shown.flatMap { listOf(it.first, it.second) }
    // 0 always in view (the totals start there).
    val top = maxOf(0.0, all.max())
    val bottom = minOf(0.0, all.min())
    val range = YRange.of(bottom, top, lines = 5)
    // A waterfall as candles: a candle spans open..close at any sign, where a
    // stacked bar's hidden base breaks once the net worth is negative.
    fun candle(color: Color) = CandlestickCartesianLayer.Candle(
        body = LineComponent(Fill(color), thickness = BAR_WIDTH),
        topWick = LineComponent(Fill.Transparent, thickness = 0.dp),
    )
    val candles = remember(bars, upColor, downColor, totalColor) {
        val total = candle(totalColor)
        val up = candle(upColor)
        val down = candle(downColor)
        object : CandlestickCartesianLayer.CandleProvider {
            override fun getCandle(entry: CandlestickCartesianLayerModel.Entry, key: Any, extraStore: ExtraStore) = when {
                bars.getOrNull(entry.x.toInt())?.total == true -> total
                entry.closing >= entry.opening -> up
                else -> down
            }

            override fun getWidestCandle(key: Any, extraStore: ExtraStore) = total
        }
    }
    val probe = remember { XProbe() }
    val chart = rememberCartesianChart(
        rememberCandlestickCartesianLayer(
            candleProvider = candles,
            candleSpacing = BAR_GAP,
            rangeProvider = range.provider,
        ),
        startAxis = rememberMoneyStartAxis(labelColor, gridColor, range = range),
        bottomAxis = rememberIndexBottomAxis(labelColor, bars.size, xLabels = bars.size, key = bars) { i ->
            bars.getOrNull(i)?.label.orEmpty()
        },
        decorations = remember(probe) { listOf(probe) },
    )
    val model = remember(shown) {
        CartesianChartModel(
            CandlestickCartesianLayerModel.build(
                opening = shown.map { it.first },
                closing = shown.map { it.second },
                low = shown.map { minOf(it.first, it.second) },
                high = shown.map { maxOf(it.first, it.second) },
            ),
        )
    }
    PcHover(
        { at, _ ->
            val i = probe.indexAt(at.x)?.takeIf { it in bars.indices } ?: return@PcHover null
            val (from, to) = shown[i]
            "${bars[i].label}: ${amountText(if (bars[i].total) to else to - from)}"
        },
    ) {
        FixedChart(chart, model, height = 200.dp, description = a11yDescription)
    }
}
