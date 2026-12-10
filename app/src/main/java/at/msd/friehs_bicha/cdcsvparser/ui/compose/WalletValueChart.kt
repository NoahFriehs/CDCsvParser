package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.ui.display.investedStepIndexes
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The overlays of the wallet chart: the running Invested and the trade days. */
internal data class WalletChartExtras(
    /** Invested per point (same length as the points); null = no line. */
    val invested: List<Double>? = null,
    /** Point indexes with a trade (dots on the value line). */
    val markers: List<Int> = emptyList(),
    val investedColor: Int = 0,
    val markerColor: Int = 0,
)

/**
 * One wallet's value per day as a line (each day at that day's price,
 * shown in the display currency at that day's rate), with the running
 * Invested dashed and a dot on every trade day. Rebuilt only when the data
 * or the theme changed (the tag guard of the other charts).
 */
@Composable
internal fun WalletValueChart(
    points: List<Pair<LocalDate, Double>>,
    lineColor: Int,
    labelColor: Int,
    gridColor: Int,
    a11yDescription: String,
    extras: WalletChartExtras = WalletChartExtras(),
) {
    val display by DisplayCurrency.state.collectAsState()
    val signature = System.identityHashCode(points).toString() + "|" + display.code + display.perEur +
        "|" + lineColor + "|" + labelColor + "|" + gridColor + "|" + extras.hashCode()
    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                applyValues(points, lineColor, labelColor, gridColor, extras)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyValues(points, lineColor, labelColor, gridColor, extras)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(160.dp),
    )
}

private fun LineChart.applyValues(
    points: List<Pair<LocalDate, Double>>,
    lineColor: Int,
    labelColor: Int,
    gridColor: Int,
    extras: WalletChartExtras,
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
    val sets = ArrayList<ILineDataSet>()
    sets.add(LineDataSet(entries, "").apply {
        color = lineColor
        lineWidth = 2f
        setDrawCircles(false)
        setDrawValues(false)
        setDrawFilled(false)
    })
    extras.invested?.takeIf { it.size == points.size }?.let { invested ->
        val investedEntries = investedStepIndexes(invested).map { i ->
            Entry(i.toFloat(), DisplayCurrency.fromEurOn(invested[i], points[i].first.toEpochDay()).toFloat())
        }
        sets.add(LineDataSet(investedEntries, "").apply {
            mode = LineDataSet.Mode.STEPPED
            color = extras.investedColor
            lineWidth = 1.5f
            enableDashedLine(10f, 8f, 0f)
            setDrawCircles(false)
            setDrawValues(false)
            isHighlightEnabled = false
        })
    }
    // The trade days: dots on the value line, no line between them.
    val markerEntries = extras.markers.mapNotNull { entries.getOrNull(it) }
    if (markerEntries.isNotEmpty()) {
        sets.add(LineDataSet(markerEntries, "").apply {
            color = android.graphics.Color.TRANSPARENT
            lineWidth = 0f
            setDrawCircles(true)
            setCircleColor(extras.markerColor)
            circleRadius = 3.5f
            setDrawCircleHole(false)
            setDrawValues(false)
            isHighlightEnabled = false
        })
    }
    data = LineData(sets)
    invalidate()
}
