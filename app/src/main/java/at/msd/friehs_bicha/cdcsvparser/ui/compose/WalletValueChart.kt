package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * One wallet's value per day as a plain line (each day at that day's
 * price, shown in the display currency at that day's rate). Rebuilt only
 * when the data or the theme changed (the tag guard of the other charts).
 */
@Composable
internal fun WalletValueChart(
    points: List<Pair<LocalDate, Double>>,
    lineColor: Int,
    labelColor: Int,
    gridColor: Int,
    a11yDescription: String,
) {
    val display by DisplayCurrency.state.collectAsState()
    val signature = System.identityHashCode(points).toString() + "|" + display.code + display.perEur +
        "|" + lineColor + "|" + labelColor + "|" + gridColor
    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                applyValues(points, lineColor, labelColor, gridColor)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyValues(points, lineColor, labelColor, gridColor)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp),
    )
}

private fun LineChart.applyValues(points: List<Pair<LocalDate, Double>>, lineColor: Int, labelColor: Int, gridColor: Int) {
    description.isEnabled = false
    legend.isEnabled = false
    axisRight.isEnabled = false
    setScaleEnabled(false)
    setPinchZoom(false)
    isHighlightPerTapEnabled = false
    isHighlightPerDragEnabled = false
    setNoDataTextColor(labelColor)

    val locale = Locale.getDefault()
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)
    xAxis.position = XAxis.XAxisPosition.BOTTOM
    xAxis.setDrawGridLines(false)
    xAxis.setDrawAxisLine(false)
    xAxis.labelCount = 4
    xAxis.textColor = labelColor
    xAxis.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String =
            points.getOrNull(value.toInt())?.first?.format(dateFormat) ?: ""
    }
    axisLeft.setDrawAxisLine(false)
    axisLeft.gridColor = gridColor
    axisLeft.enableGridDashedLine(8f, 6f, 0f)
    axisLeft.setLabelCount(4, false)
    axisLeft.textColor = labelColor
    axisLeft.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = compactEuro(value.toDouble(), locale, DisplayCurrency.symbol)
    }
    val entries = points.mapIndexed { i, (day, eur) ->
        Entry(i.toFloat(), DisplayCurrency.fromEurOn(eur, day.toEpochDay()).toFloat())
    }
    data = LineData(LineDataSet(entries, "").apply {
        color = lineColor
        lineWidth = 2f
        setDrawCircles(false)
        setDrawValues(false)
        setDrawFilled(false)
    })
    invalidate()
}
