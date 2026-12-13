package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.app.FireOverview
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.LimitLine
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import java.time.YearMonth
import java.util.Locale

/** The chart's lines on one month axis (x = months since [FireChartSeries.start]), in EUR. */
internal data class FireChartSeries(
    val start: YearMonth,
    val history: List<Pair<Float, Double>>,
    val expected: List<Pair<Float, Double>>,
    val p10: List<Pair<Float, Double>>,
    val p50: List<Pair<Float, Double>>,
    val p90: List<Pair<Float, Double>>,
    val target: Double?,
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
 * replaces the projection and splits at the stop. [nominal] = the projected
 * values in the euros of their month (the history is as recorded; the FIRE
 * number line is dropped - it is a today's-euros figure).
 */
internal fun fireChartSeries(fire: FireOverview, now: YearMonth, nominal: Boolean = false): FireChartSeries {
    val start = fire.history.firstOrNull()?.first?.takeIf { it < now } ?: now
    fun x(month: YearMonth): Float = (month.year * 12L + month.monthValue - (start.year * 12L + start.monthValue)).toFloat()
    val origin = x(now) to fire.investableEur
    val years = fire.phase.ifEmpty { fire.projection }
    fun line(pick: (FireOverview.ProjectionYear) -> Double) = listOf(origin) + years.map {
        val month = now.plusYears(it.year.toLong())
        x(month) to (if (nominal) fire.nominal(pick(it), month, now) else pick(it))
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
        history = fire.history.map { (m, v) -> x(m) to v },
        expected = expected,
        p10 = p10,
        p50 = p50,
        p90 = p90,
        target = fire.fireNumberEur.takeIf { !nominal },
        afterExpected = afterExpected,
        afterP10 = afterP10,
        afterP50 = afterP50,
        afterP90 = afterP90,
    )
}

@Composable
internal fun FireChart(
    series: FireChartSeries,
    lineColor: Int,
    bandColor: Int,
    afterLineColor: Int,
    afterBandColor: Int,
    backgroundColor: Int,
    targetColor: Int,
    labelColor: Int,
    a11yDescription: String,
) {
    val display by DisplayCurrency.state.collectAsState()
    val colors = FireChartColors(lineColor, bandColor, afterLineColor, afterBandColor, backgroundColor, targetColor, labelColor)
    val signature = series.hashCode().toString() + "|" + display.code + display.perEur + "|" + colors.hashCode()
    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                applyFire(series, colors)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyFire(series, colors)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier.fillMaxWidth().height(220.dp),
    )
}

private data class FireChartColors(
    val line: Int,
    val band: Int,
    val afterLine: Int,
    val afterBand: Int,
    val background: Int,
    val target: Int,
    val label: Int,
)

private fun LineChart.applyFire(series: FireChartSeries, colors: FireChartColors) {
    val labelColor = colors.label
    val backgroundColor = colors.background
    description.isEnabled = false
    legend.isEnabled = false
    axisRight.isEnabled = false
    setScaleEnabled(false)
    setPinchZoom(false)
    isHighlightPerTapEnabled = false
    isHighlightPerDragEnabled = false
    setNoDataTextColor(labelColor)
    // The card's colour, so the band's lower cover blends in.
    setBackgroundColor(backgroundColor)

    val locale = Locale.getDefault()
    xAxis.position = XAxis.XAxisPosition.BOTTOM
    xAxis.setDrawGridLines(false)
    xAxis.setDrawAxisLine(false)
    xAxis.textColor = labelColor
    xAxis.granularity = 12f
    xAxis.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = series.start.plusMonths(value.toLong()).year.toString()
    }
    // No horizontal grid: the band's lower cover would cut it.
    axisLeft.setDrawGridLines(false)
    axisLeft.setDrawAxisLine(false)
    axisLeft.textColor = labelColor
    axisLeft.setLabelCount(5, false)
    axisLeft.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = compactEuro(value.toDouble(), locale, DisplayCurrency.symbol)
    }

    fun shown(points: List<Pair<Float, Double>>) = points.map { (x, eur) -> Entry(x, DisplayCurrency.fromEur(eur).toFloat()) }
    val target = series.target?.let { DisplayCurrency.fromEur(it) }
    // The upper band of the decades after the stop runs to many times the
    // rest: it is clipped at the top rather than flattening the way there.
    val all = (series.history + series.expected + series.p10 + series.p90 + series.afterExpected + series.afterP10)
        .map { DisplayCurrency.fromEur(it.second) }
    val bottom = minOf(0.0, all.minOrNull() ?: 0.0)
    axisLeft.axisMinimum = bottom.toFloat()
    axisLeft.axisMaximum = (maxOf(all.maxOrNull() ?: 0.0, target ?: 0.0) * 1.08).toFloat().coerceAtLeast(1f)
    axisLeft.removeAllLimitLines()
    if (target != null) {
        axisLeft.addLimitLine(LimitLine(target.toFloat()).apply {
            this.lineColor = colors.target
            lineWidth = 1.5f
            enableDashedLine(10f, 6f, 0f)
        })
    }

    // The 10-90 % band: the p90 area in the band colour, then the p10 area in
    // the background colour over it (the library fills down to the axis only).
    fun area(points: List<Pair<Float, Double>>, color: Int) = LineDataSet(shown(points), "").apply {
        setDrawValues(false)
        setDrawCircles(false)
        this.color = color
        lineWidth = 0f
        setDrawFilled(true)
        fillColor = color
        fillAlpha = 255
        setFillFormatter { _, _ -> bottom.toFloat() }
    }
    fun line(points: List<Pair<Float, Double>>, width: Float, color: Int, alpha: Int = 255) = LineDataSet(shown(points), "").apply {
        setDrawValues(false)
        setDrawCircles(false)
        this.lineWidth = width
        setColor(color, alpha)
    }
    val sets = buildList {
        add(area(series.p90, colors.band))
        add(area(series.p10, backgroundColor))
        if (series.afterExpected.isNotEmpty()) {
            add(area(series.afterP90, colors.afterBand))
            add(area(series.afterP10, backgroundColor))
            add(line(series.afterP50, 1f, colors.afterLine, 140))
            add(line(series.afterExpected, 2f, colors.afterLine))
        }
        add(line(series.p50, 1f, colors.line, 140))
        if (series.history.isNotEmpty()) add(line(series.history, 2f, colors.line))
        add(line(series.expected, 2f, colors.line))
    }
    data = LineData(sets)
    extraBottomOffset = 4f
    invalidate()
}
