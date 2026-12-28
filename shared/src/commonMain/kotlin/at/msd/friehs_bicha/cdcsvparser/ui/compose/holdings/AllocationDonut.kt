package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_slice
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no_allocation_data
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.donutStats
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcHover
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.chartSliceColors
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.donutSlices
import at.msd.friehs_bicha.cdcsvparser.ui.display.sliceName
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Hole radius as a share of the outer radius. */
private const val HOLE = 0.62f

/** Slices below this share get no percentage label (they would overlap). */
private const val LABEL_MIN_SHARE = 0.05

/**
 * The allocation donut: a Canvas ring with the total in the hole, percentage
 * labels on the larger slices and a wrapping legend below. Empty state is
 * plain text.
 */
@Composable
fun AllocationDonut(rows: List<WalletRow>, modifier: Modifier = Modifier) {
    // The donut follows the card scope: outside wallets and the internal
    // fiat buffer stay out of the donut - see donutSlices().
    val sliceable = donutSlices(rows)
    if (sliceable.isEmpty()) {
        Text(
            text = stringResource(Res.string.no_allocation_data),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
        )
        return
    }
    val total = sliceable.sumOf { it.assetValue }
    // Non-graphical data path: the slice summary (top 5 + the rest) is
    // announced on the chart node; built from the same sorted data the
    // ring below draws.
    val donutStatsLocal = donutStats(sliceable.map { it.sliceName to it.assetValue }, 5)
    // Composable string calls outside lambdas (@Composable can't run inside
    // a buildString/joinToString lambda) - at most 5 slices, a loop is fine.
    val sliceTexts = ArrayList<String>(donutStatsLocal.top.size)
    for (slice in donutStatsLocal.top) {
        sliceTexts.add(
            stringResource(Res.string.a11y_donut_slice, slice.name, "${(slice.share * 100).roundToInt()}%"),
        )
    }
    val donutA11y = stringResource(Res.string.a11y_donut_label) + ": " +
        sliceTexts.joinToString(", ") +
        (if (donutStatsLocal.moreCount > 0) {
            " " + pluralStringResource(Res.plurals.a11y_donut_more, donutStatsLocal.moreCount, donutStatsLocal.moreCount)
        } else "") +
        stringResource(Res.string.a11y_donut_total, formatAmountToString(total))
    // Slices (and the legend that follows their order) go by allocation:
    // biggest slice first.
    val slices = sliceable.sortedByDescending { it.assetValue }
    // One color per named slice; the small rest shares a neutral one, so no
    // two legend entries wear the same dot.
    val palette = chartSliceColors()
    val restColor = MaterialTheme.colorScheme.outline
    val named = palette.size
    fun colorOf(i: Int) = palette.getOrElse(i) { restColor }
    val localeTag = Fmt.languageTag()
    val labelStyle = TextStyle(fontSize = 11.sp)
    val measurer = rememberTextMeasurer()

    Column(
        modifier = modifier
            .fillMaxWidth()
            // One node for the whole chart: the slice summary replaces the
            // drawn labels and the legend texts.
            .clearAndSetSemantics { contentDescription = donutA11y },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
            PcHover({ at, size ->
                sliceAt(at, size, slices.map { it.assetValue })?.let { slices[it] }
                    ?.let { "${it.sliceName}: ${formatAmountToString(it.assetValue)} · ${Fmt.percent(it.assetValue / total, 1, localeTag)}" }
            }) {
                Canvas(Modifier.size(150.dp)) {
                    val outer = min(size.width, size.height) / 2f
                    val ring = outer * (1f - HOLE)
                    val mid = outer - ring / 2f
                    val arcSize = Size(mid * 2f, mid * 2f)
                    val topLeft = Offset(center.x - mid, center.y - mid)
                    // Clockwise from 12 o'clock.
                    var start = -90f
                    slices.forEachIndexed { i, slice ->
                        val share = if (total > 0) slice.assetValue / total else 0.0
                        val sweep = (share * 360.0).toFloat()
                        drawArc(
                            color = colorOf(i),
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = ring),
                        )
                        if (share >= LABEL_MIN_SHARE) {
                            val angle = (start + sweep / 2f) * PI.toFloat() / 180f
                            val layout = measurer.measure(Fmt.percent(share, 1, localeTag), labelStyle)
                            val bg = colorOf(i)
                            drawText(
                                textLayoutResult = layout,
                                color = if (bg.luminance() > 0.4f) Color.Black else Color.White,
                                topLeft = Offset(
                                    center.x + mid * cos(angle) - layout.size.width / 2f,
                                    center.y + mid * sin(angle) - layout.size.height / 2f,
                                ),
                            )
                        }
                        start += sweep
                    }
                }
            }
            // The display currency, like the a11y description of the same chart.
            if (total > 0) {
                Text(
                    text = formatAmountToString(total, 0),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // Wraps at large font scales instead of clipping.
        FlowRow(
            itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            slices.take(named).forEachIndexed { i, slice ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .background(colorOf(i), CircleShape),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = slice.sliceName,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (slices.size > named) {
                Text(
                    text = "+${slices.size - named}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The slice of [values] at [at] of a ring drawn clockwise from 12 o'clock into [size]; null = in the hole or beside it. */
internal fun sliceAt(at: Offset, size: IntSize, values: List<Double>): Int? {
    val total = values.sum()
    if (total <= 0.0) return null
    val outer = min(size.width, size.height) / 2f
    val x = at.x - size.width / 2f
    val y = at.y - size.height / 2f
    if (hypot(x, y) !in outer * HOLE..outer) return null
    val turn = ((atan2(x, -y) / (2 * PI)) + 1.0) % 1.0
    var end = 0.0
    return values.indexOfFirst { v -> end += v / total; turn < end }.takeIf { it >= 0 }
}
