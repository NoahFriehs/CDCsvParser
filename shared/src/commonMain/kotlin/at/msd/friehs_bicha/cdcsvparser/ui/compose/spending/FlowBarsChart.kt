package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fees_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_invest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_spend
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.FixedChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SelectionBand
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.XProbe
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.YRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.amountText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.chartTaps
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberIndexBottomAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberMoneyStartAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcHover
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import com.patrykandpatrick.vico.compose.cartesian.CartesianChart
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import org.jetbrains.compose.resources.stringResource

/**
 * The flows per period as stacked bars: spending, fees + cash, investing and
 * the saved rest stack up to the income (a negative rest hangs below 0). A
 * period without bank data shows only what it knows (spending, investing).
 * A tap selects a period ([onSelect]); [selected] is shaded.
 */
@Composable
fun FlowBarsChart(
    periods: List<FlowPeriod>,
    selected: Int?,
    spendColor: Color,
    otherColor: Color,
    investColor: Color,
    saveColor: Color,
    labelColor: Color,
    gridColor: Color,
    a11yDescription: String,
    onSelect: (Int) -> Unit,
) {
    if (periods.isEmpty()) return
    val display by DisplayCurrency.state.collectAsState()
    val select by rememberUpdatedState(onSelect)
    // One series per stack part, in drawing order from the axis outwards.
    val series = remember(periods, display.chartKey) {
        fun shown(eur: Double) = DisplayCurrency.fromEur(eur)
        listOf(
            periods.map { shown(it.spendEur) },
            periods.map { shown(it.feesEur + it.cashEur) },
            periods.map { shown(it.investEur) },
            periods.map { if (it.bank) shown(it.saveEur) else 0.0 },
        )
    }
    val top = periods.indices.maxOf { i -> series.sumOf { maxOf(it[i], 0.0) } }
    val bottom = periods.indices.minOf { i -> series.sumOf { minOf(it[i], 0.0) } }
    val range = YRange.of(minOf(0.0, bottom), top, lines = 5)
    val columns = listOf(spendColor, otherColor, investColor, saveColor).map {
        rememberLineComponent(fill = Fill(it), thickness = BAR_WIDTH)
    }
    val layer = rememberColumnCartesianLayer(
        columnProvider = ColumnCartesianLayer.ColumnProvider.series(columns),
        groupSpacing = BAR_GAP,
        stackKeyProvider = ColumnCartesianLayer.StackKeyProvider.Stacked,
        stackSpacing = 0.dp,
        rangeProvider = range.provider,
    )
    val probe = remember { XProbe() }
    val names = listOf(Res.string.flows_spend, Res.string.flows_fees_cash, Res.string.flows_invest, Res.string.flows_save).map { stringResource(it) }
    val band = remember(labelColor) { SelectionBand(labelColor.copy(alpha = 0.16f)) }
    val persistent: (CartesianChart.PersistentMarkerScope.(ExtraStore) -> Unit)? =
        remember(selected, band) { selected?.let { index -> { band at index } } }
    val chart = rememberCartesianChart(
        layer,
        startAxis = rememberMoneyStartAxis(labelColor, gridColor, range = range),
        bottomAxis = rememberIndexBottomAxis(labelColor, periods.size, xLabels = 6, key = periods) { i ->
            periods.getOrNull(i)?.label ?: ""
        },
        decorations = remember(probe) { listOf(probe) },
        persistentMarkers = persistent,
    )
    val model = remember(series) {
        CartesianChartModel(ColumnCartesianLayerModel.build { series.forEach { series(it) } })
    }
    PcHover(
        { at, _ ->
            val i = probe.indexAt(at.x)?.takeIf { it in periods.indices } ?: return@PcHover null
            // The saved rest is unknown without bank data.
            val parts = names.indices.filter { it < 3 || periods[i].bank }.map { "${names[it]}: ${amountText(series[it][i])}" }
            (listOf(periods[i].label) + parts).joinToString("\n")
        },
    ) {
        FixedChart(
            chart, model, height = 200.dp, description = a11yDescription,
            taps = Modifier.chartTaps { at -> probe.indexAt(at.x)?.takeIf { it in periods.indices }?.let(select) },
        )
    }
}
