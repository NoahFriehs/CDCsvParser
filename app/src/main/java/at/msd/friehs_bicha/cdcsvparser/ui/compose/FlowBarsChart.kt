package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.data.BarEntry
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.highlight.Highlight
import com.github.mikephil.charting.listener.OnChartValueSelectedListener

/**
 * The flows per period as stacked bars: spending, fees + cash, investing and
 * the saved rest stack up to the income (a negative rest hangs below 0). A
 * period without bank data shows only what it knows (spending, investing).
 * A tap selects a period ([onSelect]). Same factory/update tag guard as
 * [SpendingHistoryChart].
 */
@Composable
internal fun FlowBarsChart(
    periods: List<FlowPeriod>,
    spendColor: Int,
    otherColor: Int,
    investColor: Int,
    saveColor: Int,
    labelColor: Int,
    gridColor: Int,
    a11yDescription: String,
    onSelect: (Int) -> Unit,
) {
    val display by DisplayCurrency.state.collectAsState()
    val select by rememberUpdatedState(onSelect)
    val signature = System.identityHashCode(periods).toString() + "|" + display.chartKey + "|" + spendColor + "|" +
        otherColor + "|" + investColor + "|" + saveColor + "|" + labelColor + "|" + gridColor
    AndroidView(
        factory = { context ->
            BarChart(context).apply {
                setOnChartValueSelectedListener(object : OnChartValueSelectedListener {
                    override fun onValueSelected(e: Entry?, h: Highlight?) {
                        e?.let { select(it.x.toInt()) }
                    }

                    override fun onNothingSelected() {}
                })
                applyFlows(periods, intArrayOf(spendColor, otherColor, investColor, saveColor), labelColor, gridColor)
                contentDescription = a11yDescription
                setTag(signature)
            }
        },
        update = { chart ->
            chart.followPrivacy()
            if (chart.getTag() != signature) {
                chart.applyFlows(periods, intArrayOf(spendColor, otherColor, investColor, saveColor), labelColor, gridColor)
                chart.contentDescription = a11yDescription
                chart.setTag(signature)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp),
    )
}

private fun BarChart.applyFlows(periods: List<FlowPeriod>, colors: IntArray, labelColor: Int, gridColor: Int) {
    legend.isEnabled = false
    setScaleEnabled(false)
    setPinchZoom(false)
    isHighlightPerDragEnabled = false
    xAxis.granularity = 1f
    applyMoneyAxes(labelColor, gridColor, xLabels = 6, yLabels = 5) { value ->
        periods.getOrNull(value.toInt())?.label ?: ""
    }
    fun shown(eur: Double) = DisplayCurrency.fromEur(eur).toFloat()
    val entries = periods.mapIndexed { i, p ->
        val save = if (p.bank) shown(p.saveEur) else 0f
        BarEntry(i.toFloat(), floatArrayOf(shown(p.spendEur), shown(p.feesEur + p.cashEur), shown(p.investEur), save))
    }
    val set = BarDataSet(entries, "").apply {
        setDrawValues(false)
        this.colors = colors.toList()
        highLightAlpha = 60
    }
    val top = entries.maxOfOrNull { e -> e.yVals.filter { it > 0 }.sum() } ?: 0f
    val bottom = entries.minOfOrNull { e -> e.yVals.filter { it < 0 }.sum() } ?: 0f
    axisLeft.axisMaximum = (top * 1.1f).coerceAtLeast(1f)
    axisLeft.axisMinimum = minOf(0f, bottom * 1.1f)
    data = BarData(set).apply { barWidth = 0.7f }
    extraBottomOffset = 4f
    invalidate()
}
