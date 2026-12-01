package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.components.LimitLine
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.formatter.ValueFormatter
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Monthly spend as bars, the months over [limitEur] in [overColor], the
 * budget itself as a dashed limit line (named in the caption below the
 * chart - a label on the line collides with the bars). Same factory/update tag guard as
 * [ChartLine]: the chart is only rebuilt when the data or the theme changed.
 */
@Composable
internal fun SpendingHistoryChart(
    months: List<Pair<YearMonth, Double>>,
    limitEur: Double?,
    barColor: Int,
    overColor: Int,
    limitColor: Int,
    labelColor: Int,
    gridColor: Int,
    a11yDescription: String,
) {
    val signature = System.identityHashCode(months).toString() + "|" + limitEur +
        "|" + barColor + "|" + overColor + "|" + limitColor + "|" + labelColor + "|" + gridColor
    AndroidView(
        factory = { context ->
            BarChart(context).apply {
                applyHistory(months, limitEur, barColor, overColor, limitColor, labelColor, gridColor)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            if (chart.getTag() != signature) {
                chart.applyHistory(months, limitEur, barColor, overColor, limitColor, labelColor, gridColor)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp),
    )
}

private fun BarChart.applyHistory(
    months: List<Pair<YearMonth, Double>>,
    limitEur: Double?,
    barColor: Int,
    overColor: Int,
    limitColor: Int,
    labelColor: Int,
    gridColor: Int,
) {
    description.isEnabled = false
    legend.isEnabled = false
    axisRight.isEnabled = false
    setScaleEnabled(false)
    setPinchZoom(false)
    isHighlightPerTapEnabled = false
    isHighlightPerDragEnabled = false
    setNoDataTextColor(labelColor)

    val locale = Locale.getDefault()
    val monthFormat = DateTimeFormatter.ofPattern("MM/yy", locale)
    xAxis.position = XAxis.XAxisPosition.BOTTOM
    xAxis.setDrawGridLines(false)
    xAxis.setDrawAxisLine(false)
    xAxis.granularity = 1f
    xAxis.labelCount = 6
    xAxis.textColor = labelColor
    xAxis.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String =
            months.getOrNull(value.toInt())?.first?.format(monthFormat) ?: ""
    }

    axisLeft.setDrawAxisLine(false)
    axisLeft.gridColor = gridColor
    axisLeft.enableGridDashedLine(8f, 6f, 0f)
    axisLeft.setLabelCount(5, false)
    axisLeft.textColor = labelColor
    axisLeft.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = compactEuro(value.toDouble(), locale)
    }
    axisLeft.removeAllLimitLines()
    // Keep the budget line inside the drawn range even in cheap months.
    val top = maxOf(months.maxOfOrNull { it.second } ?: 0.0, limitEur ?: 0.0)
    axisLeft.axisMaximum = (top * 1.1).toFloat().coerceAtLeast(1f)
    axisLeft.axisMinimum = minOf(0.0, months.minOfOrNull { it.second } ?: 0.0).toFloat()
    if (limitEur != null) {
        axisLeft.addLimitLine(LimitLine(limitEur.toFloat()).apply {
            lineColor = limitColor
            lineWidth = 1.5f
            enableDashedLine(10f, 6f, 0f)
        })
    }

    val entries = months.mapIndexed { i, (_, eur) -> BarEntry(i.toFloat(), eur.toFloat()) }
    val set = BarDataSet(entries, "").apply {
        setDrawValues(false)
        colors = months.map { (_, eur) -> if (limitEur != null && eur > limitEur) overColor else barColor }
    }
    data = BarData(set).apply { barWidth = 0.7f }
    extraBottomOffset = 4f
    invalidate()
}
