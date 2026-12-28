package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.ui.platform.pcSettings
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.floor
import com.patrykandpatrick.vico.compose.cartesian.axis.BaseAxis
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import com.patrykandpatrick.vico.compose.cartesian.CartesianChart
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.CartesianDrawingContext
import com.patrykandpatrick.vico.compose.cartesian.layer.CartesianLayerDimensions
import com.patrykandpatrick.vico.compose.cartesian.CartesianMeasuringContext
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.axis.Axis
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisGuidelineComponent
import com.patrykandpatrick.vico.compose.cartesian.axis.rememberAxisLabelComponent
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModel
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarker
import com.patrykandpatrick.vico.compose.cartesian.decoration.Decoration
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Position
import com.patrykandpatrick.vico.compose.common.component.LineComponent
import com.patrykandpatrick.vico.compose.common.component.TextComponent
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Axis label size of the money charts. */
internal val AXIS_TEXT = 10.sp

/**
 * The y axis of the money charts: compact display-currency labels every
 * step of [range], no axis line or ticks, a
 * dashed horizontal grid in [gridColor] (null = none). Re-created on a
 * privacy toggle or a display currency switch, so the labels follow both; the
 * width is always that of the real labels, or masking them moved the chart.
 */
@Composable
internal fun rememberMoneyStartAxis(
    labelColor: Color,
    gridColor: Color?,
    range: YRange,
): VerticalAxis<Axis.Position.Vertical.Start> {
    val masked = Privacy.hidden
    val symbol = DisplayCurrency.symbol
    val localeTag = Fmt.languageTag()
    val formatter = remember(masked, symbol, localeTag, range.step) {
        CartesianValueFormatter { _, value, _ -> compactEuro(value, localeTag, symbol, step = range.step) }
    }
    val guideline = gridColor?.let { rememberAxisGuidelineComponent(fill = Fill(it)) }
    val step = range.step
    val widest = remember(range, symbol, localeTag) { widestAxisLabel(range, localeTag, symbol) }
    return VerticalAxis.rememberStart(
        size = BaseAxis.Size.Text(widest),
        line = null,
        label = rememberAxisLabelComponent(style = TextStyle(color = labelColor, fontSize = AXIS_TEXT)),
        valueFormatter = formatter,
        tick = null,
        guideline = guideline,
        itemPlacer = remember(step) { VerticalAxis.ItemPlacer.step({ step }) },
    )
}

/** The longest label of the money axis over [range], never masked: only its width is used. */
internal fun widestAxisLabel(range: YRange, localeTag: String, symbol: String): String {
    val step = range.step
    val first = (range.min / step).roundToLong()
    val last = (range.max / step).roundToLong()
    return (first..last.coerceAtLeast(first)).map { compactEuro(it * step, localeTag, symbol, respectPrivacy = false, step = step) }
        .maxBy { it.length }
}

/**
 * The x axis of the money charts: about [xLabels] labels over [count]
 * evenly spaced points (index x values), [xLabel] names a point; no axis
 * line, ticks or vertical grid. [edgeToEdge] (line charts) = the first and
 * last label sit inside the plot: centered on the edge points they would
 * push the line in from both sides.
 */
@Composable
internal fun rememberIndexBottomAxis(
    labelColor: Color,
    count: Int,
    xLabels: Int,
    key: Any?,
    edgeToEdge: Boolean = false,
    xLabel: (Int) -> String,
): HorizontalAxis<Axis.Position.Horizontal.Bottom> {
    val spacing = ceil(count.toDouble() / xLabels).toInt().coerceAtLeast(1)
    val placer = remember(spacing, edgeToEdge) { HorizontalAxis.ItemPlacer.aligned(spacing = { spacing }, shiftExtremeLabels = edgeToEdge) }
    return rememberTickBottomAxis(labelColor, key, placer, xLabel)
}

/** [rememberIndexBottomAxis] with the labels where [itemPlacer] puts them. */
@Composable
internal fun rememberTickBottomAxis(
    labelColor: Color,
    key: Any?,
    itemPlacer: HorizontalAxis.ItemPlacer,
    xLabel: (Int) -> String,
): HorizontalAxis<Axis.Position.Horizontal.Bottom> {
    val formatter = remember(key) {
        CartesianValueFormatter { _, value, _ -> xLabel(value.toInt()) }
    }
    return HorizontalAxis.rememberBottom(
        line = null,
        label = rememberAxisLabelComponent(style = TextStyle(color = labelColor, fontSize = AXIS_TEXT)),
        valueFormatter = formatter,
        tick = null,
        guideline = null,
        itemPlacer = itemPlacer,
    )
}

/**
 * Labels centered on the given x [indices], and nowhere else. The library's
 * own placer moves the first and the last label in from the edges, onto
 * their neighbours.
 */
internal class TickPlacer(indices: List<Int>) : HorizontalAxis.ItemPlacer {
    private val values = indices.map { it.toDouble() }

    override fun getShiftExtremeLabels(context: CartesianMeasuringContext): Boolean = false

    override fun getLabelValues(
        context: CartesianDrawingContext,
        visibleXRange: ClosedFloatingPointRange<Double>,
        fullXRange: ClosedFloatingPointRange<Double>,
        maxLabelWidth: Float,
    ): List<Double> = values

    override fun getWidthMeasurementLabelValues(
        context: CartesianMeasuringContext,
        layerDimensions: CartesianLayerDimensions,
        fullXRange: ClosedFloatingPointRange<Double>,
    ): List<Double> = values

    override fun getHeightMeasurementLabelValues(
        context: CartesianMeasuringContext,
        layerDimensions: CartesianLayerDimensions,
        fullXRange: ClosedFloatingPointRange<Double>,
        maxLabelWidth: Float,
    ): List<Double> = values

    override fun getStartLayerMargin(
        context: CartesianMeasuringContext, layerDimensions: CartesianLayerDimensions, tickThickness: Float, maxLabelWidth: Float,
    ): Float = 0f

    override fun getEndLayerMargin(
        context: CartesianMeasuringContext, layerDimensions: CartesianLayerDimensions, tickThickness: Float, maxLabelWidth: Float,
    ): Float = 0f
}

/** Room for tall charts and long names: a PC, or a tablet held sideways. A phone held sideways is wide but low. */
@Composable
internal fun roomyWindow(): Boolean {
    if (pcSettings != null) return true
    val window = LocalWindowInfo.current.containerSize
    return with(LocalDensity.current) { window.width.toDp() >= 900.dp && window.height.toDp() >= 600.dp }
}

/** A chart as wide as a whole window needs more height than on a phone. */
@Composable
internal fun chartHeight(phone: Dp): Dp = if (roomyWindow()) phone * 1.5f else phone

/** A chart that neither scrolls nor zooms; [description] is all TalkBack reads of it. */
@Composable
internal fun FixedChart(
    chart: CartesianChart,
    model: CartesianChartModel,
    height: Dp,
    description: String,
    taps: Modifier = Modifier,
) {
    CartesianChartHost(
        chart = chart,
        model = model,
        scrollState = rememberFixedScroll(),
        zoomState = rememberFitZoom(),
        modifier = Modifier
            .fillMaxWidth()
            .height(chartHeight(height))
            .then(taps)
            // The summary rides the chart node (TalkBack reads it on focus).
            .clearAndSetSemantics { contentDescription = description },
    )
}

/** No scrolling: the charts show all their data at once. */
@Composable
private fun rememberFixedScroll() = rememberVicoScrollState(scrollEnabled = false)

/** No zoom: the content is fitted to the chart width. */
@Composable
private fun rememberFitZoom() =
    rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.Content, minZoom = Zoom.Content, maxZoom = Zoom.Content)

/**
 * Records where the chart drew its values, so a tap can be mapped back to
 * an x index and a y value ([chartTaps]). Taps are handled outside the
 * chart's own marker: the library re-reports a visible marker when the
 * chart re-enters composition, which would replay the last tap.
 */
internal class XProbe : Decoration {
    private var start = 0f
    private var xSpacing = 0f
    private var minX = 0.0
    private var xStep = 1.0
    private var top = 0f
    private var bottom = 0f
    private var minY = 0.0
    private var maxY = 0.0

    override fun drawOverLayers(context: CartesianDrawingContext) {
        with(context) {
            start = layerBounds.left + layerDimensions.startPadding - scroll
            xSpacing = layerDimensions.xSpacing
            minX = ranges.minX
            xStep = ranges.xStep
            top = layerBounds.top
            bottom = layerBounds.bottom
            val y = ranges.getYRange(null)
            minY = y.minY
            maxY = y.maxY
        }
    }

    /** The nearest x index to pixel [px]; null before the first draw. */
    fun indexAt(px: Float): Int? =
        if (xSpacing > 0f) (minX + (px - start) / xSpacing * xStep).roundToInt() else null

    /** The pixel distance of x index [index] from pixel [px]. */
    fun distance(index: Int, px: Float): Float = abs(start + ((index - minX) / xStep).toFloat() * xSpacing - px)

    /** The pixel distance of the point ([index], [value]) from ([px], [py]). */
    fun distance(index: Int, value: Double, px: Float, py: Float): Float {
        if (maxY <= minY) return distance(index, px)
        val y = bottom - ((value - minY) / (maxY - minY)).toFloat() * (bottom - top)
        return hypot(distance(index, px), y - py)
    }

    /** The y value at pixel [py]. */
    fun valueAt(py: Float): Double =
        if (bottom > top) minY + (bottom - py) / (bottom - top) * (maxY - minY) else 0.0
}

/**
 * Reports taps on the chart (see [XProbe]); with [drag], a sideways drag
 * reports every position it passes, like a moving tap. The gesture keeps
 * running across recompositions and always calls the latest [onTap].
 */
internal fun Modifier.chartTaps(drag: Boolean = false, onTap: (Offset) -> Unit): Modifier = composed {
    val current by rememberUpdatedState(onTap)
    val taps = pointerInput(Unit) { detectTapGestures { current(it) } }
    if (drag) taps.pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> current(change.position) } } else taps
}

/** One vertical line at x index [index]; [label] null = the line alone. */
internal data class VLine(
    val index: Int,
    val label: String? = null,
    /** The label at the top (else at the bottom). */
    val top: Boolean = true,
    /** The label left of the line (else right of it). */
    val left: Boolean = false,
)

/**
 * Vertical lines over the layer height at x indexes, optionally labelled;
 * drawn behind the data ([behind]) or over it.
 */
internal class VerticalLines(
    private val lines: List<VLine>,
    private val line: LineComponent,
    private val label: TextComponent? = null,
    private val behind: Boolean = true,
) : Decoration {
    override fun drawUnderLayers(context: CartesianDrawingContext) {
        if (behind) draw(context)
    }

    override fun drawOverLayers(context: CartesianDrawingContext) {
        if (!behind) draw(context)
    }

    private fun draw(context: CartesianDrawingContext) = with(context) {
        val start = layerBounds.left + layerDimensions.startPadding - scroll
        lines.forEach { l ->
            val x = start + ((l.index - ranges.minX) / ranges.xStep).toFloat() * layerDimensions.xSpacing
            if (x < layerBounds.left - 1 || x > layerBounds.right + 1) return@forEach
            line.drawVertical(context, x, layerBounds.top, layerBounds.bottom)
            val text = l.label ?: return@forEach
            label?.draw(
                context = context,
                text = text,
                x = x,
                y = if (l.top) layerBounds.top else layerBounds.bottom,
                horizontalPosition = if (l.left) Position.Horizontal.Start else Position.Horizontal.End,
                verticalPosition = if (l.top) Position.Vertical.Bottom else Position.Vertical.Top,
            )
        }
    }
}

/** Shades the slot of one x value over the whole layer height (the selection). */
internal class SelectionBand(color: Color) : CartesianMarker {
    private val paint = Paint().apply { this.color = color }

    override fun drawUnderLayers(context: CartesianDrawingContext, targets: List<CartesianMarker.Target>) {
        val half = context.layerDimensions.xSpacing / 2f
        val bounds = context.layerBounds
        targets.forEach { t ->
            context.canvas.drawRect(t.canvasX - half, bounds.top, t.canvasX + half, bounds.bottom, paint)
        }
    }
}

/** Less than a pixel of a chart: the share of the top a negative bottom needs to be drawn. */
private const val INVISIBLE_DIP = 0.002

/** A y range that begins and ends on a grid line [step] apart: no visible value lies beyond the last label. */
internal data class YRange(val min: Double, val max: Double, val step: Double) {
    val provider: CartesianLayerRangeProvider get() = CartesianLayerRangeProvider.fixed(minY = min, maxY = max)

    companion object {
        /** The range around [lowest] .. [top] with at most about [lines] steps; without a span, one step above. */
        fun of(lowest: Double, top: Double, lines: Int): YRange {
            // A dip too small to see would cost a whole step below zero.
            val bottom = if (lowest < 0.0 && -lowest < top * INVISIBLE_DIP) 0.0 else lowest
            val upper = if (top > bottom) top else bottom + maxOf(abs(bottom) * 0.1, 1.0)
            var min = bottom
            var max = upper
            var step = niceStep(max - min, lines)
            // Rounding outwards can widen the span past a coarser step: settle on it.
            repeat(4) {
                min = floor(bottom / step + 1e-9) * step
                max = ceil(upper / step - 1e-9) * step
                val next = niceStep(max - min, lines)
                if (next <= step) return YRange(min, max, step)
                step = next
            }
            return YRange(min, max, step)
        }

        fun of(values: Iterable<Double>, lines: Int): YRange = of(values.minOrNull() ?: 0.0, values.maxOrNull() ?: 0.0, lines)
    }
}

/** A step line: across at the old value, then up or down at the new x. */
internal val SteppedLine = object : LineCartesianLayer.Interpolator {
    override fun interpolate(
        context: CartesianDrawingContext,
        path: Path,
        points: List<Offset>,
        visibleIndexRange: IntRange,
    ) {
        for (index in visibleIndexRange) {
            val point = points[index]
            if (index == visibleIndexRange.first) {
                path.moveTo(point.x, point.y)
            } else {
                path.lineTo(point.x, points[index - 1].y)
                path.lineTo(point.x, point.y)
            }
        }
    }
}
