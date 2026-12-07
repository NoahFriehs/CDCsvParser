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
)

/**
 * Maps the core's lines onto one month axis: the history at its months, the
 * projection from [now] (today's investable value) at yearly steps.
 */
internal fun fireChartSeries(fire: FireOverview, now: YearMonth): FireChartSeries {
    val start = fire.history.firstOrNull()?.first?.takeIf { it < now } ?: now
    fun x(month: YearMonth): Float = (month.year * 12L + month.monthValue - (start.year * 12L + start.monthValue)).toFloat()
    val origin = x(now) to fire.investableEur
    fun line(pick: (FireOverview.ProjectionYear) -> Double) =
        listOf(origin) + fire.projection.map { x(now.plusYears(it.year.toLong())) to pick(it) }
    return FireChartSeries(
        start = start,
        history = fire.history.map { (m, v) -> x(m) to v },
        expected = line { it.deterministicEur },
        p10 = line { it.p10Eur },
        p50 = line { it.p50Eur },
        p90 = line { it.p90Eur },
        target = fire.fireNumberEur,
    )
}

@Composable
internal fun FireChart(
    series: FireChartSeries,
    lineColor: Int,
    bandColor: Int,
    backgroundColor: Int,
    targetColor: Int,
    labelColor: Int,
    a11yDescription: String,
) {
    val display by DisplayCurrency.state.collectAsState()
    val signature = series.hashCode().toString() + "|" + display.code + display.perEur + "|" + lineColor + "|" + bandColor + "|" + backgroundColor
    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                applyFire(series, lineColor, bandColor, backgroundColor, targetColor, labelColor)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyFire(series, lineColor, bandColor, backgroundColor, targetColor, labelColor)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier.fillMaxWidth().height(220.dp),
    )
}

private fun LineChart.applyFire(
    series: FireChartSeries,
    lineColor: Int,
    bandColor: Int,
    backgroundColor: Int,
    targetColor: Int,
    labelColor: Int,
) {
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
    val all = (series.history + series.expected + series.p10 + series.p90).map { DisplayCurrency.fromEur(it.second) }
    val bottom = minOf(0.0, all.minOrNull() ?: 0.0)
    axisLeft.axisMinimum = bottom.toFloat()
    axisLeft.axisMaximum = (maxOf(all.maxOrNull() ?: 0.0, target ?: 0.0) * 1.08).toFloat().coerceAtLeast(1f)
    axisLeft.removeAllLimitLines()
    if (target != null) {
        axisLeft.addLimitLine(LimitLine(target.toFloat()).apply {
            this.lineColor = targetColor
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
    fun line(points: List<Pair<Float, Double>>, width: Float, alpha: Int = 255) = LineDataSet(shown(points), "").apply {
        setDrawValues(false)
        setDrawCircles(false)
        this.lineWidth = width
        setColor(lineColor, alpha)
    }
    val sets = buildList {
        add(area(series.p90, bandColor))
        add(area(series.p10, backgroundColor))
        add(line(series.p50, 1f, 140))
        if (series.history.isNotEmpty()) add(line(series.history, 2f))
        add(line(series.expected, 2f))
    }
    data = LineData(sets)
    extraBottomOffset = 4f
    invalidate()
}
