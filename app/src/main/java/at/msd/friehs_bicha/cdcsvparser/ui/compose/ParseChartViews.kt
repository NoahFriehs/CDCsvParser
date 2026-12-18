package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import android.graphics.drawable.GradientDrawable
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.LimitLine
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import com.github.mikephil.charting.utils.ColorTemplate

/** At most this many buckets draw a per-point circle: on a
 *  dense series the circles are pure clutter - the line and the selection
 *  highlight carry the reading. */
internal const val MAX_CIRCLE_BUCKETS = 24

/**
 * MPAndroidChart line chart for one bucketed series (themed,
 * selection callback, sparse circles). The first [estimatedCount] points
 * (leading, chronological) are priced by first-price back-fill rather than
 * real history and are drawn dashed in a faded shade; the rest solid.
 *
 * Data + theme + listener live in [applyChartState] and are applied from
 * BOTH `factory` and `update` (see there).
 */
@Composable
internal fun ChartLine(
    points: List<ChartPoint>,
    timeFrame: TimeFrame,
    estimatedCount: Int,
    lineColor: Int,
    labelColor: Int,
    gridColor: Int,
    /** Localized summary of the drawn series (non-graphical data path). */
    a11yDescription: String,
    onPointSelected: (ChartPoint?) -> Unit,
    /** The benchmark value per point (null = no line there); null = no benchmark. */
    benchmark: List<Double?>? = null,
    benchmarkColor: Int = 0,
    /** Vertical markers: (point index, label). */
    markers: List<Pair<Int, String>> = emptyList(),
    markerColor: Int = 0,
) {
    // Rendering signature: the apply happens (re)only when the data or the
    // theme actually changed. A selection-only change (the tooltip state)
    // must NOT reset the chart, or the fresh highlight would be cleared in
    // the very recomposition it triggered.
    // Cheap to rebuild on every composition: it only guards the (costly)
    // chart re-apply below.
    val dataSignature = System.identityHashCode(points).toString() +
        "|" + estimatedCount + "|" + timeFrame +
        "|" + lineColor + "|" + labelColor + "|" + gridColor + "|" + a11yDescription +
        "|" + System.identityHashCode(benchmark) + "|" + benchmarkColor + "|" + markers.hashCode() + "|" + markerColor

    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                applyChartState(
                    points, timeFrame, estimatedCount, lineColor, labelColor, gridColor, onPointSelected,
                    benchmark, benchmarkColor, markers, markerColor,
                )
                // The summary rides the VIEW itself (TalkBack reads the
                // chart node on focus; a wrapper-level semantics node would
                // double-announce it).
                contentDescription = a11yDescription
                setTag(dataSignature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != dataSignature) {
                chart.applyChartState(
                    points, timeFrame, estimatedCount, lineColor, labelColor, gridColor, onPointSelected,
                    benchmark, benchmarkColor, markers, markerColor,
                )
                chart.contentDescription = a11yDescription
                chart.setTag(dataSignature)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp),
    )
}

/**
 * MPAndroidChart line chart for the ALL-SERIES overlay: one
 * [LineDataSet] per visible series (plus its dashed estimated prefix, same
 * convention as [ChartLine]) on the COMMON [grid] - the values are already
 * projected onto it (see `alignOverlay`). Values stay raw euros on the
 * single axis; the selection callback reports WHICH series was hit.
 * Crash #43: deliberately NO built-in legend - the dynamic legend.setCustom
 * (entry count flips with the All-mode toggles) triggered the
 * MPAndroidChart 3.1.0 LegendRenderer.renderLegend size-cache crash; the
 * segment row + the tap caption identify the series instead.
 *
 * Same factory/update tag-guard pattern as [ChartLine] (plans 001/007).
 */
@Composable
internal fun ChartMultiLine(
    grid: List<String>,
    series: List<AlignedSeries>,
    colors: List<Int>,
    timeFrame: TimeFrame,
    labelColor: Int,
    gridColor: Int,
    /** Localized summary of the drawn series (non-graphical data path). */
    a11yDescription: String,
    onPointSelected: (Pair<ChartSeries, ChartPoint>?) -> Unit,
) {
    val dataSignature = System.identityHashCode(grid).toString() +
        "|" + System.identityHashCode(series).toString() +
        "|" + timeFrame + "|" + labelColor + "|" + gridColor + "|" + a11yDescription
    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                applyMultiState(grid, series, colors, timeFrame, labelColor, gridColor, onPointSelected)
                // Summary on the view itself - see [ChartLine].
                contentDescription = a11yDescription
                setTag(dataSignature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != dataSignature) {
                chart.applyMultiState(grid, series, colors, timeFrame, labelColor, gridColor, onPointSelected)
                chart.contentDescription = a11yDescription
                chart.setTag(dataSignature)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp),
    )
}

internal fun LineChart.applyMultiState(
    grid: List<String>,
    series: List<AlignedSeries>,
    colors: List<Int>,
    timeFrame: TimeFrame,
    labelColor: Int,
    gridColor: Int,
    onPointSelected: (Pair<ChartSeries, ChartPoint>?) -> Unit,
) {
    applyAxesStyle(timeFrame, labelColor, gridColor) { value ->
        grid.getOrNull(value.toInt())?.let { bucketLabel(it, timeFrame) } ?: ""
    }

    val sets = ArrayList<LineDataSet>()
    // Dataset -> index into [series] (the splits keep their parent).
    val setSource = ArrayList<Int>()
    series.forEachIndexed { index, s ->
        val color = colors[index]
        val estimated = s.values.take(s.estimated)
        val real = s.values.drop(s.estimated)
        val entriesOfValues: (List<Double>, Int) -> ArrayList<Entry> = { pts, offset ->
            ArrayList<Entry>(pts.size).apply {
                pts.forEachIndexed { i, v -> add(Entry((i + offset).toFloat(), v.toFloat())) }
            }
        }
        // The same dashed-estimated / solid split as the single-series
        // chart (the dashed estimated region), per series.
        if (estimated.isNotEmpty()) {
            sets.add(LineDataSet(entriesOfValues(estimated, 0), "").apply {
                enableDashedLine(6f, 4f, 0f)
                lineWidth = 1.5f
                setDrawValues(false)
                setDrawCircles(false)
                this.color = ColorTemplate.colorWithAlpha(color, 140)
            })
            setSource.add(index)
        }
        if (real.isNotEmpty()) {
            sets.add(LineDataSet(entriesOfValues(real, s.estimated), "").apply {
                setDrawValues(false)
                lineWidth = 2f
                if (grid.size <= MAX_CIRCLE_BUCKETS) {
                    circleRadius = 3f
                    setCircleColor(color)
                    setDrawCircleHole(false)
                    setDrawCircles(true)
                } else {
                    setDrawCircles(false)
                }
                this.color = color
                styleHighlight(color)
            })
            setSource.add(index)
        }
    }
    // Same stale-highlight reset as the single-series chart.
    highlightValues(null)
    data = LineData(*sets.toTypedArray())

    // Crash #43 fix: NO built-in legend - the dynamic legend.setCustom
    // (entry count flips with the All-mode series toggles) hit the
    // MPAndroidChart 3.1.0 LegendRenderer.renderLegend size-cache bug
    // (IndexOutOfBoundsException). The segment row above already identifies
    // the visible series, and the tap caption names the hit series.
    legend.isEnabled = false

    // Selection: the highlight knows the DATASET index - map it back to
    // the series it belongs to. The entry's x is the GLOBAL grid index
    // (the splits carry a matching offset), so key + value resolve
    // directly (the caption names the series).
    setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
        override fun onValueSelected(entry: Entry, highlight: Highlight) {
            val srcIndex = setSource.getOrNull(highlight.getDataSetIndex()) ?: return
            val s = series.getOrNull(srcIndex) ?: return
            val i = entry.x.toInt()
            val key = grid.getOrNull(i) ?: return
            if (i >= s.values.size) return
            onPointSelected(s.series to ChartPoint(key, s.values[i]))
        }

        override fun onNothingSelected() {
            onPointSelected(null)
        }
    })
    setTouchEnabled(true)
    // Re-fit the viewport to the whole dataset: the AndroidView is RETAINED
    // across frame switches (the update path), so a zoomed viewport of the
    // previous frame would hide most of the new grid - including the last
    // (live-pinned) slot on the intraday frames.
    fitScreen()
    invalidate()
}

/**
 * Data + theme + selection handling for the line chart. Called from BOTH
 * the `factory` and the `update` block: on rotation / resize the
 * AndroidView is recreated and only `factory` runs - if the dataset lived
 * only in `update`, a fresh chart could stay empty forever (the reported
 * "messed up forever" bug). The x-axis label formatter is (re)assigned here
 * too, so it always resolves labels through the CURRENT points list.
 *
 * MPAndroidChart's renderers hard-code light-mode colors (the axis labels
 * are black in their constructors) - every visible element is
 * themed explicitly from the Compose scheme.
 *
 * Reduced motion: the 3.1.0 chart animates ONLY via explicit
 * animateX/animateY/animateXY calls (verified in the library source: no
 * implicit entry/exit animation, no global switch). This app never calls
 * any of them, so under the system's "remove animations" setting the chart
 * is static - if an animate* call is ever added here, gate it on
 * rememberReduceMotion().
 */
internal fun LineChart.applyChartState(
    points: List<ChartPoint>,
    timeFrame: TimeFrame,
    estimatedCount: Int,
    lineColor: Int,
    labelColor: Int,
    gridColor: Int,
    onPointSelected: (ChartPoint?) -> Unit,
    benchmark: List<Double?>? = null,
    benchmarkColor: Int = 0,
    markers: List<Pair<Int, String>> = emptyList(),
    markerColor: Int = 0,
) {
    legend.isEnabled = false
    // The chart may ask beyond the data range when zoomed.
    applyAxesStyle(timeFrame, labelColor, gridColor) { value ->
        points.getOrNull(value.toInt())?.let { bucketLabel(it.key, timeFrame) } ?: ""
    }
    xAxis.removeAllLimitLines()
    // A label takes about a fifth of the width: it goes on top where it
    // fits, else at the bottom, else the line stands alone (no overlap). In
    // the right quarter a label sits left of its line (else it is cut off).
    val width = maxOf(points.size / 5, 1)
    val rows = listOf(mutableListOf<IntRange>(), mutableListOf())
    markers.forEach { (index, label) ->
        val left = index > points.size * 3 / 4
        val span = if (left) (index - width)..index else index..(index + width)
        val row = rows.indexOfFirst { taken -> taken.none { it.first <= span.last && span.first <= it.last } }
        if (row >= 0) rows[row] += span
        xAxis.addLimitLine(LimitLine(index.toFloat(), if (row >= 0) label else "").apply {
            this.lineColor = markerColor
            lineWidth = 1f
            enableDashedLine(8f, 6f, 0f)
            textColor = markerColor
            textSize = 10f
            labelPosition = when {
                row == 0 && left -> LimitLine.LimitLabelPosition.LEFT_TOP
                row == 0 -> LimitLine.LimitLabelPosition.RIGHT_TOP
                left -> LimitLine.LimitLabelPosition.LEFT_BOTTOM
                else -> LimitLine.LimitLabelPosition.RIGHT_BOTTOM
            }
        })
    }
    xAxis.setDrawLimitLinesBehindData(true)

    val estimated = points.take(estimatedCount)
    val real = points.drop(estimatedCount)
    val sets = ArrayList<LineDataSet>(2)
    if (estimated.isNotEmpty()) {
        sets.add(LineDataSet(entriesOf(estimated, offset = 0), "").apply {
            enableDashedLine(6f, 4f, 0f)
            lineWidth = 1.5f
            setDrawValues(false)
            setDrawCircles(false)
            color = ColorTemplate.colorWithAlpha(lineColor, 140)
        })
    }
    if (real.isNotEmpty()) {
        sets.add(LineDataSet(entriesOf(real, offset = estimated.size), "").apply {
            setDrawValues(false)
            lineWidth = 2.5f
            if (real.size <= MAX_CIRCLE_BUCKETS) {
                circleRadius = 3f
                setCircleColor(lineColor)
                setDrawCircleHole(false)
                setDrawCircles(true)
            } else {
                setDrawCircles(false)
            }
            this.color = lineColor
            // A single series gets a soft fill that fades toward the axis.
            setDrawFilled(true)
            fillDrawable = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    ColorTemplate.colorWithAlpha(lineColor, 90),
                    ColorTemplate.colorWithAlpha(lineColor, 0),
                ),
            )
            styleHighlight(lineColor)
        })
    }
    // The benchmark: a thin dashed line on the same x indices, never
    // selectable (the tooltip stays the portfolio's).
    val benchmarkEntries = benchmark.orEmpty().mapIndexedNotNull { i, v -> v?.let { Entry(i.toFloat(), it.toFloat()) } }
    if (benchmarkEntries.isNotEmpty()) {
        sets.add(LineDataSet(benchmarkEntries, "").apply {
            enableDashedLine(10f, 6f, 0f)
            lineWidth = 1.8f
            setDrawValues(false)
            setDrawCircles(false)
            color = benchmarkColor
            isHighlightEnabled = false
        })
    }
    // Drop the chart's internal highlight on every (re)apply.
    // The apply happens exactly when the data/theme changes (the tag guard
    // in ChartLine) - a selection change alone never re-applies - so this
    // clears the stale highlight (the orange line that survived a
    // series/time-frame/range switch) AND makes sure no highlight index
    // from the old data is carried across `data =` (the crash-shape state
    // the phone crash was suspected in; the Compose tooltip, nulled by the
    // chip clicks, stays the single source of selection truth).
    // `highlightValues(null)` is the 3.1.0 idiom: stores null, no NPE.
    highlightValues(null)
    data = LineData(*sets.toTypedArray())

    // Selection -> the Compose tooltip above the chart. The
    // listener is (re)assigned on every apply so it always captures the
    // CURRENT points list. (v3.1.0 touches highlight by default - the
    // touch-enabled flag below is the only gate needed.)
    setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
        override fun onValueSelected(entry: Entry, highlight: Highlight) {
            onPointSelected(points.getOrNull(entry.x.toInt()))
        }

        override fun onNothingSelected() {
            onPointSelected(null)
        }
    })
    setTouchEnabled(true)
    // Re-fit as above (the retained viewport of the previous frame).
    fitScreen()
    invalidate()
}

/**
 * The axes shared by both charts: x labels along the bottom, no vertical
 * grid, a dashed horizontal grid without the y axis line, compact € y
 * labels, and no right axis. [xLabel] maps an x index to its bucket label.
 */
private fun LineChart.applyAxesStyle(
    timeFrame: TimeFrame,
    labelColor: Int,
    gridColor: Int,
    xLabel: (Float) -> String,
) {
    xAxis.granularity = 1f
    // The day/intraday labels are long enough ("20.01.26",
    // "26.10 06:00", "14:00") that 8 per axis run into each other.
    val xLabels = when (timeFrame) {
        TimeFrame.DAY -> 4
        TimeFrame.HOURS_6 -> 3
        TimeFrame.MINUTES_15 -> 4
        else -> 6
    }
    applyMoneyAxes(labelColor, gridColor, xLabels, yLabels = 5, xLabel = xLabel)
    extraBottomOffset = 4f
}

/** The tap highlight: one thin vertical line in the series color. */
private fun LineDataSet.styleHighlight(color: Int) {
    highLightColor = ColorTemplate.colorWithAlpha(color, 160)
    highlightLineWidth = 1f
    setDrawHorizontalHighlightIndicator(false)
}
