package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.plusMonths
import at.msd.friehs_bicha.cdcsvparser.util.plusYears
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisLabelComponent
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.decoration.HorizontalLine
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.DashedShape
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import kotlin.math.abs
import kotlin.math.ceil
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number

/** The chart's lines on one month axis (x = months since [FireChartSeries.start]), in EUR. */
internal data class FireChartSeries(
    val start: YearMonth,
    val history: List<Pair<Float, Double>>,
    val expected: List<Pair<Float, Double>>,
    val p10: List<Pair<Float, Double>>,
    val p50: List<Pair<Float, Double>>,
    val p90: List<Pair<Float, Double>>,
    val target: Double?,
    /** Future euros: the FIRE number in the euros of each month (a rising line instead of [target]). */
    val targetRising: List<Pair<Float, Double>> = emptyList(),
    /** After the saving stops (empty without a withdrawal phase); joins the lines above at one point. */
    val afterExpected: List<Pair<Float, Double>> = emptyList(),
    val afterP10: List<Pair<Float, Double>> = emptyList(),
    val afterP50: List<Pair<Float, Double>> = emptyList(),
    val afterP90: List<Pair<Float, Double>> = emptyList(),
)

/**
 * Maps the core's lines onto one month axis: the history at its months, the
 * projection from [now] (today's investable value) at yearly steps. With a
 * withdrawal phase its path (saving until the stop, then withdrawing)
 * replaces the projection and splits at the stop. [nominal] = every value
 * in the euros of its month: the projection grown, the history (today's
 * euros from the core) back to as recorded, the FIRE number a rising line.
 */
internal fun fireChartSeries(fire: FireOverview, now: YearMonth, nominal: Boolean = false): FireChartSeries {
    val start = fire.history.firstOrNull()?.first?.takeIf { it < now } ?: now
    fun x(month: YearMonth): Float = (month.year * 12L + month.month.number - (start.year * 12L + start.month.number)).toFloat()
    val origin = x(now) to fire.investableEur
    val years = fire.phase.ifEmpty { fire.projection }
    fun shown(eur: Double, month: YearMonth) = if (nominal) fire.nominal(eur, month, now) else eur
    fun line(pick: (FireOverview.ProjectionYear) -> Double) = listOf(origin) + years.map {
        val month = now.plusYears(it.year.toLong())
        x(month) to shown(pick(it), month)
    }
    val stopX = fire.withdrawal?.takeIf { fire.phase.isNotEmpty() }?.start?.let { x(it) }
    // The first point at or after the stop belongs to both parts, so they join.
    fun split(points: List<Pair<Float, Double>>): Pair<List<Pair<Float, Double>>, List<Pair<Float, Double>>> {
        if (stopX == null) return points to emptyList()
        val boundary = points.indexOfFirst { it.first >= stopX }
        if (boundary < 0) return points to emptyList()
        return points.subList(0, boundary + 1) to points.subList(boundary, points.size)
    }
    val (expected, afterExpected) = split(line { it.deterministicEur })
    val (p10, afterP10) = split(line { it.p10Eur })
    val (p50, afterP50) = split(line { it.p50Eur })
    val (p90, afterP90) = split(line { it.p90Eur })
    return FireChartSeries(
        start = start,
        history = fire.history.map { (m, v) -> x(m) to shown(v, m) },
        expected = expected,
        p10 = p10,
        p50 = p50,
        p90 = p90,
        target = fire.fireNumberEur.takeIf { !nominal },
        targetRising = fire.fireNumberEur?.takeIf { nominal }?.let { number ->
            listOf(x(now) to number) + years.map {
                val month = now.plusYears(it.year.toLong())
                x(month) to shown(number, month)
            }
        }.orEmpty(),
        afterExpected = afterExpected,
        afterP10 = afterP10,
        afterP50 = afterP50,
        afterP90 = afterP90,
    )
}

/** About this many year labels along the x axis. */
private const val YEAR_LABELS = 5

@Composable
internal fun FireChart(
    series: FireChartSeries,
    lineColor: Color,
    bandColor: Color,
    afterLineColor: Color,
    afterBandColor: Color,
    backgroundColor: Color,
    targetColor: Color,
    labelColor: Color,
    a11yDescription: String,
) {
    val display by DisplayCurrency.state.collectAsState()
    val shown = remember(series, display.chartKey) { series.inDisplayCurrency() }
    val target = series.target?.let { DisplayCurrency.fromEur(it) }
    // The upper band of the decades after the stop runs to many times the
    // rest: it is clipped at the top rather than flattening the way there.
    val all = (shown.history + shown.expected + shown.p10 + shown.p90 + shown.afterExpected + shown.afterP10 + shown.targetRising)
        .map { it.second }
    val bottom = minOf(0.0, all.minOrNull() ?: 0.0)
    val range = YRange.of(bottom, maxOf(all.maxOrNull() ?: 0.0, target ?: 0.0), lines = 5)

    // The 10-90 % band: the p90 area in the band colour, then the p10 area in
    // the card's colour over it (an area fills down to the axis only). No
    // horizontal grid for that reason: the lower cover would cut it.
    @Composable
    fun area(color: Color) = LineCartesianLayer.rememberLine(
        fill = remember { LineCartesianLayer.LineFill.single(Fill.Transparent) },
        stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 0.dp),
        areaFill = remember(color, bottom) { LineCartesianLayer.AreaFill.single(Fill(color), splitY = { bottom }) },
    )

    @Composable
    fun line(color: Color, width: Dp, dashed: Boolean = false) = LineCartesianLayer.rememberLine(
        fill = remember(color) { LineCartesianLayer.LineFill.single(Fill(color)) },
        stroke = if (dashed) {
            LineCartesianLayer.LineStroke.Dashed(thickness = width, dashLength = 10.dp, gapLength = 6.dp)
        } else {
            LineCartesianLayer.LineStroke.Continuous(thickness = width)
        },
    )
    val faded = 140 / 255f
    // Series order = drawing order; empty parts are left out of both lists.
    val parts = buildList {
        add(shown.p90 to area(bandColor))
        add(shown.p10 to area(backgroundColor))
        add(shown.afterP90 to area(afterBandColor))
        add(shown.afterP10 to area(backgroundColor))
        add(shown.afterP50 to line(afterLineColor.copy(alpha = faded), 1.dp))
        add(shown.afterExpected to line(afterLineColor, 2.dp))
        add(shown.p50 to line(lineColor.copy(alpha = faded), 1.dp))
        add(shown.history to line(lineColor, 2.dp))
        add(shown.expected to line(lineColor, 2.dp))
        add(shown.targetRising to line(targetColor, 1.5.dp, dashed = true))
    }.filter { it.first.isNotEmpty() }

    val targetLine = rememberLineComponent(
        fill = Fill(targetColor),
        thickness = 1.5.dp,
        shape = DashedShape(dashLength = 10.dp, gapLength = 6.dp),
    )
    val probe = remember { XProbe() }
    val decorations = remember(target, targetLine, probe) {
        listOfNotNull(probe, target?.let { HorizontalLine(y = { target }, line = targetLine) })
    }
    val maxX = parts.maxOfOrNull { (points, _) -> points.maxOf { it.first } } ?: 0f
    val yearStep = ceil(maxX / 12.0 / YEAR_LABELS).toInt().coerceAtLeast(1) * 12
    val chart = rememberCartesianChart(
        rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(parts.map { it.second }),
            rangeProvider = range.provider,
        ),
        startAxis = rememberMoneyStartAxis(labelColor, gridColor = null, range = range),
        bottomAxis = HorizontalAxis.rememberBottom(
            line = null,
            label = rememberAxisLabelComponent(style = TextStyle(color = labelColor, fontSize = AXIS_TEXT)),
            valueFormatter = remember(series.start) {
                CartesianValueFormatter { _, value, _ -> series.start.plusMonths(value.toLong()).year.toString() }
            },
            tick = null,
            guideline = null,
            itemPlacer = remember(yearStep) { HorizontalAxis.ItemPlacer.aligned(spacing = { yearStep }, shiftExtremeLabels = true) },
        ),
        decorations = decorations,
    )
    val model = remember(parts.map { it.first }) {
        CartesianChartModel(
            LineCartesianLayerModel.build {
                parts.forEach { (points, _) -> series(x = points.map { it.first }, y = points.map { it.second }) }
            },
        )
    }
    // The one line from the past through the projection; its points stand a year apart there.
    val way = remember(shown) { shown.history + shown.expected + shown.afterExpected }
    PcHover(
        { at, _ ->
            val x = probe.indexAt(at.x) ?: return@PcHover null
            way.minByOrNull { abs(it.first - x) }?.let { (month, value) -> "${DateFormats.month(series.start.plusMonths(month.toLong()))}: ${amountText(value)}" }
        }, line = true,
    ) {
        CartesianChartHost(
            chart = chart,
            model = model,
            scrollState = rememberFixedScroll(),
            zoomState = rememberFitZoom(),
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight(220.dp))
                .clearAndSetSemantics { contentDescription = a11yDescription },
        )
    }
}

/** Every line of [this] in the display currency (today's rate). */
private fun FireChartSeries.inDisplayCurrency(): FireChartSeries {
    fun List<Pair<Float, Double>>.shown() = map { (x, eur) -> x to DisplayCurrency.fromEur(eur) }
    return copy(
        history = history.shown(),
        expected = expected.shown(),
        p10 = p10.shown(),
        p50 = p50.shown(),
        p90 = p90.shown(),
        targetRising = targetRising.shown(),
        afterExpected = afterExpected.shown(),
        afterP10 = afterP10.shown(),
        afterP50 = afterP50.shown(),
        afterP90 = afterP90.shown(),
    )
}
