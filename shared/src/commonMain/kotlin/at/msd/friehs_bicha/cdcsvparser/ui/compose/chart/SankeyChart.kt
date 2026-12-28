package at.msd.friehs_bicha.cdcsvparser.ui.compose.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthSankey
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_desc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_selected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_selected_debt
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.PcHover
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.chartSliceColors
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.jetbrains.compose.resources.stringResource

/**
 * The net-worth composition Sankey ([NetWorthSankey]): holdings → asset
 * class → assets → net worth + liabilities. Tapping a node or a band names
 * its value and its share of the assets under the diagram.
 */
@Composable
fun NetWorthSankeyChart(model: SankeyModel, modifier: Modifier = Modifier, onPicked: (List<String>) -> Unit = {}) {
    val nodeById = remember(model) { model.nodes.associateBy { it.id } }
    // The right side's total (net worth + loans = assets + shortfall): the
    // share base for that side, the assets total for everything else.
    val rightTotal = remember(model) { model.nodes.filter { it.column == 3 }.sumOf { it.value } }
    SankeyChart(
        model = model,
        columns = 4,
        description = stringResource(
            Res.string.networth_sankey_desc,
            model.nodes.filter { it.column == 1 || it.column == 3 }
                .joinToString(", ") { "${it.label} ${StringHelper.formatAmountToString(it.value)}" },
        ),
        hint = stringResource(tapText(Res.string.networth_sankey_hint, Res.string.networth_sankey_hint_pc)),
        modifier = modifier,
        onPicked = onPicked,
    ) { label, value, endId ->
        val debt = nodeById[endId]?.let { it.column == 3 || it.kind == SankeyKind.SHORTFALL } == true
        val base = if (debt) rightTotal else model.assetsTotal
        val share = if (base > 0.0) value / base * 100.0 else 0.0
        stringResource(
            if (debt) Res.string.networth_sankey_selected_debt else Res.string.networth_sankey_selected,
            label,
            StringHelper.formatAmountToString(value),
            StringHelper.formatAmountToString(share, 1, "%"),
        )
    }
}

/**
 * A Sankey of [model] in [columns] columns ([NetWorthSankey.layout]): bands
 * take their source's colour, a hub's (TOTAL) bands the colour of where they
 * lead. Tapping a node or a band shows [selectedText] (label, value and the
 * id of the node it ends at) under the diagram, else [hint].
 */
@Composable
fun SankeyChart(
    model: SankeyModel,
    columns: Int,
    description: String,
    hint: String,
    modifier: Modifier = Modifier,
    height: Dp = 300.dp,
    nodeGap: Dp = 12.dp,
    /** The ids at a tapped part: a node, or both ends of a band; empty = beside everything. */
    onPicked: (List<String>) -> Unit = {},
    selectedText: @Composable (label: String, value: Double, endId: String) -> String,
) {
    val colors = MaterialTheme.colorScheme
    val (violet, teal, amber, _, red) = chartSliceColors()   // areas: never the scheme's text tints
    fun colorOf(kind: SankeyKind): Color = when (kind) {
        SankeyKind.CRYPTO -> violet
        SankeyKind.STOCKS -> teal
        SankeyKind.CASH -> amber
        SankeyKind.OTHER_ASSETS -> colors.outline
        SankeyKind.TOTAL -> colors.onSurfaceVariant
        SankeyKind.NET -> violet
        SankeyKind.LIABILITY, SankeyKind.SHORTFALL, SankeyKind.FROM_SAVINGS -> red
        // The money-flow kinds follow the Flows bars: spend amber, fees grey, investing violet, saved teal.
        SankeyKind.INCOME, SankeyKind.SAVED -> teal
        SankeyKind.SPEND -> amber
        SankeyKind.FEES, SankeyKind.OTHER, SankeyKind.BACK_IN -> colors.outline
        SankeyKind.INVEST -> violet
    }
    val kindOf = remember(model) { model.nodes.associate { it.id to it.kind } }
    val nodeById = remember(model) { model.nodes.associateBy { it.id } }
    val measurer = rememberTextMeasurer()
    // A large window has the room a phone lacks: taller, and names of any usual length whole.
    val roomy = roomyWindow()
    val typography = MaterialTheme.typography
    val labelStyle = (if (roomy) typography.labelMedium else typography.labelSmall).copy(color = colors.onSurface)
    val picked by rememberUpdatedState(onPicked)
    // The tapped part: label, value, and the node it ends at.
    var selected by remember(model) { mutableStateOf<Triple<String, Double, String>?>(null) }
    // Room on the right for the last column's labels.
    val labelRoom = if (roomy) 176.dp else 96.dp
    val holdingGap = 4.dp
    // A dark surface swallows thin tints: the bands need more body there.
    val bandAlpha = if (isSystemInDarkTheme()) 0.55f else 0.3f

    // Read when the tap comes: they change when the window is turned or resized, and the running gesture does not end with that.
    val density by rememberUpdatedState(LocalDensity.current)
    val roomNow by rememberUpdatedState(labelRoom)
    // The part under a finger or the mouse; null = beside everything.
    fun partAt(at: Offset, size: IntSize): SankeyPart? {
        val layout = with(density) {
            NetWorthSankey.layout(
                model, size.width - roomNow.toPx(), size.height.toFloat(), 10.dp.toPx(),
                nodeGap.toPx(), holdingGap.toPx(), columns,
            )
        }
        val node = layout.rects.entries.firstOrNull { (_, r) -> at.x in r.left - 8f..r.right + 8f && at.y in r.top..r.bottom }?.key?.let { nodeById[it] }
        if (node != null) return SankeyPart(listOf(node.id), node.label, node.value, node.id)
        val link = NetWorthSankey.bandAt(layout.bands, at.x, at.y)?.link ?: return null
        return SankeyPart(listOf(link.from, link.to), "${nodeById[link.from]?.label} → ${nodeById[link.to]?.label}", link.value, link.to)
    }

    Column(modifier) {
        PcHover({ at, size -> partAt(at, size)?.let { "${it.label}: ${StringHelper.formatAmountToString(it.value)}" } }) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (roomy) height * ROOMY_HEIGHT else height)
                    .semantics { contentDescription = description }
                    .pointerInput(model) {
                        detectTapGestures { tap ->
                            val part = partAt(tap, size)
                            picked(part?.ids.orEmpty())
                            selected = part?.let { Triple(it.label, it.value, it.endId) }
                        }
                    },
            ) {
                val nodeWidth = 10.dp.toPx()
                val layout = NetWorthSankey.layout(
                    model, size.width - labelRoom.toPx(), size.height, nodeWidth, nodeGap.toPx(), holdingGap.toPx(),
                    columns,
                )
                for (band in layout.bands) {
                    val from = kindOf[band.link.from] ?: SankeyKind.TOTAL
                    val tint = colorOf(if (from == SankeyKind.TOTAL) kindOf[band.link.to] ?: from else from)
                    val half = band.thickness / 2f
                    val mid = (band.x0 + band.x1) / 2f
                    val path = Path().apply {
                        moveTo(band.x0, band.y0 - half)
                        cubicTo(mid, band.y0 - half, mid, band.y1 - half, band.x1, band.y1 - half)
                        lineTo(band.x1, band.y1 + half)
                        cubicTo(mid, band.y1 + half, mid, band.y0 + half, band.x0, band.y0 + half)
                        close()
                    }
                    drawPath(path, tint.copy(alpha = bandAlpha))
                }
                val step = (size.width - labelRoom.toPx() - nodeWidth) / (columns - 1)
                // A label is skipped only where it would overlap the one above it; the line box is taller than its letters.
                val boxAir = 3.dp.toPx()
                val labelBottom = HashMap<Int, Float>()
                for ((id, r) in layout.rects.entries.sortedBy { it.value.top }) {
                    val node = nodeById[id] ?: continue
                    drawRect(colorOf(node.kind), Offset(r.left, r.top), Size(r.right - r.left, r.bottom - r.top))
                    val maxWidth = if (node.column == columns - 1) {
                        labelRoom.toPx() - 4.dp.toPx()
                    } else {
                        step - nodeWidth - 4.dp.toPx()
                    }
                    val text = measurer.measure(
                        node.label,
                        style = labelStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxWidth.toInt().coerceAtLeast(1)),
                    )
                    val y = ((r.top + r.bottom) / 2f - text.size.height / 2f).coerceAtLeast(0f)
                    if (y < (labelBottom[node.column] ?: 0f) - boxAir) continue
                    labelBottom[node.column] = y + text.size.height
                    drawText(text, topLeft = Offset(r.right + 4.dp.toPx(), y))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        val info = selected
        Text(
            text = if (info == null) hint else selectedText(info.first, info.second, info.third),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

/** A node or a band: the [ids] it touches, its name and value, and the node it ends at. */
private class SankeyPart(val ids: List<String>, val label: String, val value: Double, val endId: String)

private const val ROOMY_HEIGHT = 1.7f
