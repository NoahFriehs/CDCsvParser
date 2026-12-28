package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.FixedChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SelectionBand
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.XProbe
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.YRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.amountText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.chartTaps
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberIndexBottomAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberMoneyStartAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcHover
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import com.patrykandpatrick.vico.compose.cartesian.CartesianChart
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.ColumnCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.decoration.HorizontalLine
import com.patrykandpatrick.vico.compose.cartesian.layer.ColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberColumnCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.DashedShape
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import kotlinx.datetime.YearMonth

/** Bar and gap width before the fit-to-width zoom: bars fill 70 % of a slot. */
internal val BAR_WIDTH = 14.dp
internal val BAR_GAP = 6.dp

/**
 * Monthly spend as bars, the months over [limitEur] in [overColor], the
 * budget itself as a dashed limit line (named in the caption below the
 * chart - a label on the line collides with the bars). A tap selects a month
 * ([onSelect]); [selected] is shaded.
 */
@Composable
internal fun SpendingHistoryChart(
    months: List<Pair<YearMonth, Double>>,
    limitEur: Double?,
    barColor: Color,
    overColor: Color,
    limitColor: Color,
    labelColor: Color,
    gridColor: Color,
    a11yDescription: String,
    selected: Int? = null,
    onSelect: ((Int) -> Unit)? = null,
) {
    if (months.isEmpty()) return
    val display by DisplayCurrency.state.collectAsState()
    val select by rememberUpdatedState(onSelect)
    // The display currency: each month at its last day's rate, the budget at today's.
    val shown = remember(months, display.chartKey) {
        months.map { (m, eur) -> DisplayCurrency.fromEurOn(eur, m.lastDay.toEpochDays()) }
    }
    val limit = limitEur?.let { DisplayCurrency.fromEur(it) }
    // Keep the budget line inside the drawn range even in cheap months.
    val top = maxOf(shown.maxOrNull() ?: 0.0, limit ?: 0.0)
    val minY = minOf(0.0, shown.minOrNull() ?: 0.0)
    val range = YRange.of(minY, top, lines = 5)
    val bar = rememberLineComponent(fill = Fill(barColor), thickness = BAR_WIDTH)
    val over = rememberLineComponent(fill = Fill(overColor), thickness = BAR_WIDTH)
    // At the limit is over, like the category row and the 100 % alert; judged in EUR: the bars and the line use different days' rates.
    val columns = remember(months, limitEur, bar, over) {
        object : ColumnCartesianLayer.ColumnProvider {
            private fun isOver(x: Double) = limitEur != null && (months.getOrNull(x.toInt())?.second ?: 0.0) >= limitEur

            override fun getColumn(entry: ColumnCartesianLayerModel.Entry, extraStore: ExtraStore) =
                if (isOver(entry.x)) over else bar

            override fun getWidestSeriesColumn(seriesKey: Any, seriesIndex: Int, extraStore: ExtraStore) = bar
        }
    }
    val limitLine = rememberLineComponent(
        fill = Fill(limitColor),
        thickness = 1.5.dp,
        shape = DashedShape(dashLength = 10.dp, gapLength = 6.dp),
    )
    val probe = remember { XProbe() }
    val decorations = remember(limit, limitLine, probe) {
        listOfNotNull(probe, limit?.let { HorizontalLine(y = { limit }, line = limitLine) })
    }
    val band = remember(labelColor) { SelectionBand(labelColor.copy(alpha = 0.16f)) }
    val persistent: (CartesianChart.PersistentMarkerScope.(ExtraStore) -> Unit)? =
        remember(selected, band) { selected?.let { index -> { band at index } } }
    val chart = rememberCartesianChart(
        rememberColumnCartesianLayer(columnProvider = columns, groupSpacing = BAR_GAP, rangeProvider = range.provider),
        startAxis = rememberMoneyStartAxis(labelColor, gridColor, range = range),
        bottomAxis = rememberIndexBottomAxis(labelColor, months.size, xLabels = 6, key = months) { i ->
            months.getOrNull(i)?.first?.let { DateFormats.axisMonth(it) } ?: ""
        },
        decorations = decorations,
        persistentMarkers = persistent,
    )
    val model = remember(shown) {
        CartesianChartModel(ColumnCartesianLayerModel.build { series(shown) })
    }
    PcHover(
        { at, _ ->
            probe.indexAt(at.x)?.takeIf { it in months.indices }?.let { "${DateFormats.month(months[it].first)}: ${amountText(shown[it])}" }
        },
    ) {
        FixedChart(
            chart, model, height = 180.dp, description = a11yDescription,
            taps = Modifier.chartTaps { at -> probe.indexAt(at.x)?.takeIf { it in months.indices }?.let { select?.invoke(it) } },
        )
    }
}
