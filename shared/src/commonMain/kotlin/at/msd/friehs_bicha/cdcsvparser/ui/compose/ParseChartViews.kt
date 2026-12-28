package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.axis.Axis
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.LineCartesianLayerModel
import com.patrykandpatrick.vico.compose.cartesian.decoration.Decoration
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLine
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.DashedShape
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.component.rememberLineComponent
import com.patrykandpatrick.vico.compose.common.component.rememberShapeComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import kotlin.math.abs
import org.jetbrains.compose.resources.stringResource

/** At most this many buckets draw a per-point circle: on a
 *  dense series the circles are pure clutter - the line and the selection
 *  highlight carry the reading. */
internal const val MAX_CIRCLE_BUCKETS = 24

/** The faded shade of an estimated prefix and the tap line. */
private const val ESTIMATED_ALPHA = 140 / 255f
private const val HIGHLIGHT_ALPHA = 160 / 255f

/**
 * The line chart for one bucketed series (themed, selection callback,
 * sparse circles). The first [estimatedCount] points (leading,
 * chronological) are priced by first-price back-fill rather than real
 * history and are drawn dashed in a faded shade; the rest solid with a soft
 * fill. A tap (or a sideways drag) selects the nearest point; a new data set
 * drops the selection line.
 */
@Composable
internal fun ChartLine(
    points: List<ChartPoint>,
    timeFrame: TimeFrame,
    estimatedCount: Int,
    lineColor: Color,
    labelColor: Color,
    gridColor: Color,
    /** Localized summary of the drawn series (non-graphical data path). */
    a11yDescription: String,
    onPointSelected: (ChartPoint?) -> Unit,
    /** The benchmark value per point (null = no line there); null = no benchmark. */
    benchmark: List<Double?>? = null,
    benchmarkColor: Color = Color.Unspecified,
    /** Vertical markers: (point index, label). */
    markers: List<Pair<Int, String>> = emptyList(),
    markerColor: Color = Color.Unspecified,
) {
    if (points.isEmpty()) return
    val select by rememberUpdatedState(onPointSelected)
    var selected by remember(points) { mutableStateOf<Int?>(null) }
    val estimated = estimatedCount.coerceIn(0, points.size)
    // The solid part starts at the last estimated point, so the two join.
    val realFrom = (estimated - 1).coerceAtLeast(0)
    val benchmarkPoints = remember(benchmark) {
        benchmark.orEmpty().mapIndexedNotNull { i, v -> v?.let { i to it } }
    }
    // Remembered with the two providers below: new ones re-measure and redraw
    // the whole chart on every recomposition of the panel.
    val range = remember(points, benchmarkPoints) { YRange.of(points.map { it.value } + benchmarkPoints.map { it.second }, lines = 5) }

    val lines = buildList {
        if (estimated > 0) add(estimatedLine(lineColor))
        add(
            LineCartesianLayer.rememberLine(
                fill = remember(lineColor) { LineCartesianLayer.LineFill.single(Fill(lineColor)) },
                stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.5.dp),
                areaFill = remember(lineColor) {
                    LineCartesianLayer.AreaFill.single(
                        Fill(Brush.verticalGradient(listOf(lineColor.copy(alpha = 90 / 255f), lineColor.copy(alpha = 0f)))),
                    )
                },
                pointProvider = circles(lineColor, points.size - estimated),
            ),
        )
        // The benchmark: a thin dashed line on the same x indexes, never
        // selectable (the tooltip stays the portfolio's).
        if (benchmarkPoints.isNotEmpty()) {
            add(
                LineCartesianLayer.rememberLine(
                    fill = remember(benchmarkColor) { LineCartesianLayer.LineFill.single(Fill(benchmarkColor)) },
                    stroke = LineCartesianLayer.LineStroke.Dashed(thickness = 1.8.dp, dashLength = 10.dp, gapLength = 6.dp),
                ),
            )
        }
    }
    val probe = remember { XProbe() }
    val markerLine = rememberLineComponent(
        fill = Fill(markerColor),
        thickness = 1.dp,
        shape = DashedShape(dashLength = 8.dp, gapLength = 6.dp),
    )
    val markerLabel = rememberTextComponent(style = TextStyle(color = markerColor, fontSize = 10.sp))
    val markerLines = remember(markers, points.size, markerLine, markerLabel) {
        VerticalLines(markerSlots(markers, points.size), markerLine, markerLabel, behind = true)
    }
    val highlight = rememberLineComponent(fill = Fill(lineColor.copy(alpha = HIGHLIGHT_ALPHA)), thickness = 1.dp)
    val decorations = remember(probe, markerLines, highlight, selected) {
        listOfNotNull<Decoration>(
            probe,
            markerLines,
            selected?.let { VerticalLines(listOf(VLine(it)), highlight, behind = false) },
        )
    }
    val chart = rememberCartesianChart(
        rememberLineCartesianLayer(
            lineProvider = remember(lines) { LineCartesianLayer.LineProvider.series(lines) },
            rangeProvider = remember(range) { range.provider },
        ),
        startAxis = rememberMoneyStartAxis(labelColor, gridColor, range = range),
        bottomAxis = rememberBucketAxis(labelColor, remember(points) { points.map { it.key } }, timeFrame),
        decorations = decorations,
    )
    val model = remember(points, estimated, benchmarkPoints) {
        CartesianChartModel(
            LineCartesianLayerModel.build {
                if (estimated > 0) series(x = (0 until estimated).toList(), y = points.take(estimated).map { it.value })
                series(x = (realFrom until points.size).toList(), y = points.drop(realFrom).map { it.value })
                if (benchmarkPoints.isNotEmpty()) {
                    series(x = benchmarkPoints.map { it.first }, y = benchmarkPoints.map { it.second })
                }
            },
        )
    }
    PcHover(
        { at, _ ->
            probe.indexAt(at.x)?.coerceIn(points.indices)?.let { points[it] }?.let { "${bucketLabel(it.key, timeFrame)}: ${amountText(it.value)}" }
        }, line = true,
    ) {
        CartesianChartHost(
            chart = chart,
            model = model,
            scrollState = rememberFixedScroll(),
            zoomState = rememberFitZoom(),
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight(180.dp))
                .chartTaps(drag = true) { at ->
                    probe.indexAt(at.x)?.coerceIn(points.indices)?.let { i ->
                        if (selected != i) {
                            selected = i
                            select(points[i])
                        }
                    }
                }
                // The summary rides the chart node (TalkBack reads it on focus).
                .clearAndSetSemantics { contentDescription = a11yDescription },
        )
    }
}

/**
 * The line chart for the ALL-SERIES overlay: one line per visible series
 * (plus its dashed estimated prefix, same convention as [ChartLine]) on the
 * COMMON [grid] - the values are already projected onto it (see
 * `alignOverlay`). All on one axis, in the display currency; a tap reports
 * WHICH series was hit (the one nearest the finger at that point). No
 * built-in legend: the segment row + the tap caption identify the series.
 */
@Composable
internal fun ChartMultiLine(
    grid: List<String>,
    series: List<AlignedSeries>,
    colors: List<Color>,
    timeFrame: TimeFrame,
    labelColor: Color,
    gridColor: Color,
    /** Localized summary of the drawn series (non-graphical data path). */
    a11yDescription: String,
    onPointSelected: (Pair<ChartSeries, ChartPoint>?) -> Unit,
) {
    val drawn = series.filter { it.values.isNotEmpty() }
    if (grid.isEmpty() || drawn.isEmpty()) return
    val select by rememberUpdatedState(onPointSelected)
    var selected by remember(grid, series) { mutableStateOf<Pair<Int, Int>?>(null) }
    val seriesNames = drawn.associate { it.series to stringResource(it.series.labelRes) }
    val range = remember(drawn) { YRange.of(drawn.flatMap { it.values }, lines = 5) }

    // Per series: its estimated prefix (if any), then the solid rest.
    val parts = buildList {
        drawn.forEach { s ->
            val color = colors[series.indexOf(s)]
            val estimated = s.estimated.coerceIn(0, s.values.size)
            if (estimated > 0) add(Triple(s, 0 until estimated, estimatedLine(color)))
            val from = (estimated - 1).coerceAtLeast(0)
            add(
                Triple(
                    s,
                    from until s.values.size,
                    LineCartesianLayer.rememberLine(
                        fill = remember(color) { LineCartesianLayer.LineFill.single(Fill(color)) },
                        stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp),
                        pointProvider = circles(color, grid.size),
                    ),
                ),
            )
        }
    }
    val probe = remember { XProbe() }
    val highlightColor = selected?.let { (s, _) -> colors.getOrNull(s) } ?: Color.Transparent
    val highlight = rememberLineComponent(fill = Fill(highlightColor.copy(alpha = HIGHLIGHT_ALPHA)), thickness = 1.dp)
    val decorations = remember(probe, highlight, selected) {
        listOfNotNull<Decoration>(
            probe,
            selected?.let { (_, i) -> VerticalLines(listOf(VLine(i)), highlight, behind = false) },
        )
    }
    val chart = rememberCartesianChart(
        rememberLineCartesianLayer(
            lineProvider = LineCartesianLayer.LineProvider.series(parts.map { it.third }),
            rangeProvider = range.provider,
        ),
        startAxis = rememberMoneyStartAxis(labelColor, gridColor, range = range),
        bottomAxis = rememberBucketAxis(labelColor, grid, timeFrame),
        decorations = decorations,
    )
    val model = remember(grid, series) {
        CartesianChartModel(
            LineCartesianLayerModel.build {
                parts.forEach { (s, indexes, _) -> series(x = indexes.toList(), y = indexes.map { s.values[it] }) }
            },
        )
    }
    PcHover(
        { at, _ ->
            val i = probe.indexAt(at.x)?.coerceIn(grid.indices) ?: return@PcHover null
            val lines = drawn.filter { i < it.values.size }
            (listOf(bucketLabel(grid[i], timeFrame)) + lines.map { "${seriesNames[it.series]}: ${amountText(it.values[i])}" }).joinToString("\n")
        }, line = true,
    ) {
        CartesianChartHost(
            chart = chart,
            model = model,
            scrollState = rememberFixedScroll(),
            zoomState = rememberFitZoom(),
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight(180.dp))
                .chartTaps(drag = true) { at ->
                    val i = probe.indexAt(at.x)?.coerceIn(grid.indices) ?: return@chartTaps
                    val value = probe.valueAt(at.y)
                    val hit = drawn.filter { i < it.values.size }.minByOrNull { abs(it.values[i] - value) }
                        ?: return@chartTaps
                    val pick = series.indexOf(hit) to i
                    if (selected != pick) {
                        selected = pick
                        select(hit.series to ChartPoint(grid[i], hit.values[i]))
                    }
                }
                .clearAndSetSemantics { contentDescription = a11yDescription },
        )
    }
}

/** The dashed, faded line of an estimated prefix. */
@Composable
private fun estimatedLine(color: Color) = LineCartesianLayer.rememberLine(
    fill = remember(color) { LineCartesianLayer.LineFill.single(Fill(color.copy(alpha = ESTIMATED_ALPHA))) },
    stroke = LineCartesianLayer.LineStroke.Dashed(thickness = 1.5.dp, dashLength = 6.dp, gapLength = 4.dp),
)

/** A dot per point while there are at most [MAX_CIRCLE_BUCKETS] of them. */
@Composable
private fun circles(color: Color, count: Int): LineCartesianLayer.PointProvider? {
    val dot = rememberShapeComponent(fill = Fill(color), shape = CircleShape)
    return remember(dot, count <= MAX_CIRCLE_BUCKETS) {
        if (count <= MAX_CIRCLE_BUCKETS) LineCartesianLayer.PointProvider.single(LineCartesianLayer.Point(dot, 6.dp)) else null
    }
}

/** The x axis of the bucket charts ([timeTicks]). */
@Composable
internal fun rememberBucketAxis(labelColor: Color, keys: List<String>, timeFrame: TimeFrame): HorizontalAxis<Axis.Position.Horizontal.Bottom> {
    val ticks = remember(keys, timeFrame) { timeTicks(keys, timeFrame) }
    val label = { i: Int -> keys.getOrNull(i)?.let(ticks.label) ?: "" }
    // A label on every point has the room to move in from the edges.
    if (ticks.indices.size == keys.size) return rememberIndexBottomAxis(labelColor, keys.size, keys.size.coerceAtLeast(1), key = ticks, edgeToEdge = true, xLabel = label)
    return rememberTickBottomAxis(labelColor, key = ticks, itemPlacer = remember(ticks) { TickPlacer(ticks.indices) }, xLabel = label)
}

/**
 * Where each marker's label goes: a label takes about a fifth of the width;
 * it goes on top where it fits, else at the bottom, else the line stands
 * alone (no overlap). In the right quarter a label sits left of its line
 * (else it is cut off).
 */
internal fun markerSlots(markers: List<Pair<Int, String>>, pointCount: Int): List<VLine> {
    val width = maxOf(pointCount / 5, 1)
    val rows = listOf(mutableListOf<IntRange>(), mutableListOf())
    return markers.map { (index, label) ->
        val left = index > pointCount * 3 / 4
        val span = if (left) (index - width)..index else index..(index + width)
        val row = rows.indexOfFirst { taken -> taken.none { it.first <= span.last && span.first <= it.last } }
        if (row >= 0) rows[row] += span
        VLine(index, label.takeIf { row >= 0 }, top = row <= 0, left = left)
    }
}

/** An amount as the axis shows it: the values are in the display currency already. */
internal fun amountText(value: Double): String = StringHelper.formatAmountToString(value, 2, DisplayCurrency.symbol)
