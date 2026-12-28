package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_series_summary
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartPoint
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartValueSeries
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.FixedChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SteppedLine
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.TimeFrame
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.XProbe
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.YRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.amountText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.bucketLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.chartSeriesStats
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.chartTaps
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberBucketAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.rememberMoneyStartAxis
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcHover
import at.msd.friehs_bicha.cdcsvparser.ui.display.investedStepIndexes
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** The overlays of the wallet chart: the running Invested and the trade days. */
internal data class WalletChartExtras(
    /** Invested per point (same length as the points); null = no line. */
    val invested: List<Double>? = null,
    /** Point indexes with a trade (dots on the value line). */
    val markers: List<Int> = emptyList(),
    val investedColor: Color = Color.Unspecified,
    val markerColor: Color = Color.Unspecified,
)

/** How far from a trade dot a tap still hits it. */
private val DOT_HIT = 24.dp

/**
 * One wallet's value per day as a line (each day at that day's price,
 * shown in the display currency at that day's rate), with the running
 * Invested dashed and a dot on every trade day.
 */
@Composable
internal fun WalletValueChart(
    points: List<Pair<LocalDate, Double>>,
    lineColor: Color,
    labelColor: Color,
    gridColor: Color,
    a11yDescription: String,
    extras: WalletChartExtras = WalletChartExtras(),
    /** A tap on a trade dot, with its day; null = the dots are not tappable. */
    onMarkerTap: ((LocalDate) -> Unit)? = null,
) {
    if (points.isEmpty()) return
    val display by DisplayCurrency.state.collectAsState()
    val markerTap by rememberUpdatedState(onMarkerTap)
    val currentPoints by rememberUpdatedState(points)
    val currentMarkers by rememberUpdatedState(extras.markers)
    val values = remember(points, display.chartKey) {
        points.map { (day, eur) -> DisplayCurrency.fromEurOn(eur, day.toEpochDays()) }
    }
    val investedSteps = remember(points, extras.invested, display.chartKey) {
        extras.invested?.takeIf { it.size == points.size }?.let { eur ->
            // Every day at its own rate, like the value line: thinned before, the steps stood at old rates.
            val invested = eur.mapIndexed { i, v -> DisplayCurrency.fromEurOn(v, points[i].first.toEpochDays()) }
            investedStepIndexes(invested).map { i -> i to invested[i] }
        }
    }
    val currentValues by rememberUpdatedState(values)
    val dots = extras.markers.filter { it in values.indices }
    val range = YRange.of(values + investedSteps.orEmpty().map { it.second }, lines = 4)

    val lines = buildList {
        add(LineCartesianLayer.rememberLine(fill = remember(lineColor) { LineCartesianLayer.LineFill.single(Fill(lineColor)) }))
        if (investedSteps != null) {
            add(
                LineCartesianLayer.rememberLine(
                    fill = remember(extras.investedColor) { LineCartesianLayer.LineFill.single(Fill(extras.investedColor)) },
                    stroke = LineCartesianLayer.LineStroke.Dashed(thickness = 1.5.dp, dashLength = 10.dp, gapLength = 8.dp),
                    interpolator = SteppedLine,
                ),
            )
        }
        if (dots.isNotEmpty()) {
            val dot = rememberShapeComponent(fill = Fill(extras.markerColor), shape = CircleShape)
            add(
                LineCartesianLayer.rememberLine(
                    fill = remember { LineCartesianLayer.LineFill.single(Fill.Transparent) },
                    stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 0.dp),
                    pointProvider = remember(dot) {
                        LineCartesianLayer.PointProvider.single(LineCartesianLayer.Point(dot, 7.dp))
                    },
                ),
            )
        }
    }
    // The figures too, as the main chart reads them out.
    val stats = remember(points, values) {
        chartSeriesStats(listOf(ChartValueSeries(a11yDescription, points.mapIndexed { i, p -> ChartPoint(p.first.toString(), values[i]) })))
    }.firstOrNull()
    val described = if (stats == null) a11yDescription else stringResource(
        Res.string.chart_series_summary,
        stats.label,
        bucketLabel(stats.firstKey, TimeFrame.DAY),
        bucketLabel(stats.lastKey, TimeFrame.DAY),
        formatAmountToString(stats.min, 2, DisplayCurrency.symbol),
        formatAmountToString(stats.max, 2, DisplayCurrency.symbol),
        formatAmountToString(stats.latest, 2, DisplayCurrency.symbol),
    )
    // Only the trade dots answer a tap, within DOT_HIT of one.
    val probe = remember { XProbe() }
    val hitPx = with(LocalDensity.current) { DOT_HIT.toPx() }
    val tappable = onMarkerTap != null && dots.isNotEmpty()
    val chart = rememberCartesianChart(
        rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(lines),
            rangeProvider = range.provider,
        ),
        startAxis = rememberMoneyStartAxis(labelColor, gridColor, range = range),
        bottomAxis = rememberBucketAxis(labelColor, remember(points) { points.map { it.first.toString() } }, TimeFrame.DAY),
        decorations = remember(probe) { listOf(probe) },
    )
    val model = remember(values, investedSteps, dots) {
        CartesianChartModel(
            LineCartesianLayerModel.build {
                series(values)
                investedSteps?.let { steps -> series(x = steps.map { it.first }, y = steps.map { it.second }) }
                if (dots.isNotEmpty()) series(x = dots, y = dots.map { values[it] })
            },
        )
    }
    PcHover(
        { at, _ ->
            probe.indexAt(at.x)?.coerceIn(points.indices)?.let { "${bucketLabel(points[it].first.toString(), TimeFrame.DAY)}: ${amountText(values[it])}" }
        }, line = true,
    ) {
        FixedChart(
            chart, model, height = 160.dp, description = described,
            taps = if (tappable) {
                Modifier.chartTaps { at ->
                    // Near the dot itself: a savings plan's dots stand so close that their columns cover the plot.
                    val near = currentMarkers.filter { it in currentValues.indices }
                        .map { it to probe.distance(it, currentValues[it], at.x, at.y) }.minByOrNull { it.second }
                    val hit = near?.takeIf { it.second <= hitPx }?.first
                    hit?.let { currentPoints.getOrNull(it)?.first }?.let { markerTap?.invoke(it) }
                }
            } else {
                Modifier
            },
        )
    }
}
