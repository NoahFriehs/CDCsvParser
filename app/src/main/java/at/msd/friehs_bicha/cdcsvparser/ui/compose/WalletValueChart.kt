package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.investedStepIndexes
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import com.github.mikephil.charting.listener.OnChartValueSelectedListener
import kotlinx.datetime.LocalDate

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
    /** A tap on a trade dot, with its day; null = the dots are not tappable. */
    onMarkerTap: ((LocalDate) -> Unit)? = null,
) {
    val display by DisplayCurrency.state.collectAsState()
    val markerTap by rememberUpdatedState(onMarkerTap)
    // Reads the current points and callback at tap time, not the ones of
    // the last data rebuild (the tag guard skips most updates).
    val currentPoints by rememberUpdatedState(points)
    val listener = remember {
        object : OnChartValueSelectedListener {
            override fun onValueSelected(e: Entry?, h: Highlight?) {
                val day = e?.let { currentPoints.getOrNull(it.x.toInt())?.first }
                if (day != null) markerTap?.invoke(day)
            }

            override fun onNothingSelected() = Unit
        }
    }
    val signature = System.identityHashCode(points).toString() + "|" + display.chartKey +
        "|" + lineColor + "|" + labelColor + "|" + gridColor + "|" + extras.hashCode()
    AndroidView(
        factory = { context ->
            LineChart(context).apply {
                setOnChartValueSelectedListener(listener)
                applyValues(points, lineColor, labelColor, gridColor, extras, onMarkerTap != null)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyValues(points, lineColor, labelColor, gridColor, extras, onMarkerTap != null)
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
    markersTappable: Boolean,
) {
    legend.isEnabled = false
    setScaleEnabled(false)
    setPinchZoom(false)
    // Only the trade dots answer a tap, and only one under the finger.
    isHighlightPerTapEnabled = markersTappable
    isHighlightPerDragEnabled = false
    maxHighlightDistance = 24f
    applyMoneyAxes(labelColor, gridColor, xLabels = 4, yLabels = 4) { value ->
        points.getOrNull(value.toInt())?.first?.let(DateFormats::shortDay) ?: ""
    }
    val entries = points.mapIndexed { i, (day, eur) ->
        Entry(i.toFloat(), DisplayCurrency.fromEurOn(eur, day.toEpochDays()).toFloat())
    }
    val sets = ArrayList<ILineDataSet>()
    sets.add(LineDataSet(entries, "").apply {
        color = lineColor
        lineWidth = 2f
        setDrawCircles(false)
        setDrawValues(false)
        setDrawFilled(false)
        isHighlightEnabled = false
    })
    extras.invested?.takeIf { it.size == points.size }?.let { invested ->
        val investedEntries = investedStepIndexes(invested).map { i ->
            Entry(i.toFloat(), DisplayCurrency.fromEurOn(invested[i], points[i].first.toEpochDays()).toFloat())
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
            isHighlightEnabled = markersTappable
            setDrawHighlightIndicators(false)
        })
    }
    data = LineData(sets)
    invalidate()
}
