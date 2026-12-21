package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import com.github.mikephil.charting.charts.BarLineChartBase
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.formatter.ValueFormatter

/**
 * The axes of the money charts: x labels along the bottom without a
 * vertical grid or axis line, compact display-currency y labels without
 * the y axis line, no right axis and no description. [gridColor] null = no
 * horizontal grid; [xLabels] null = the library's label count.
 */
internal fun BarLineChartBase<*>.applyMoneyAxes(
    labelColor: Int,
    gridColor: Int?,
    xLabels: Int?,
    yLabels: Int,
    xLabel: (Float) -> String,
) {
    description.isEnabled = false
    axisRight.isEnabled = false
    setNoDataTextColor(labelColor)
    xAxis.position = XAxis.XAxisPosition.BOTTOM
    xAxis.setDrawGridLines(false)
    xAxis.setDrawAxisLine(false)
    xLabels?.let { xAxis.labelCount = it }
    xAxis.textColor = labelColor
    xAxis.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = xLabel(value)
    }
    axisLeft.setDrawAxisLine(false)
    if (gridColor != null) {
        axisLeft.gridColor = gridColor
        axisLeft.enableGridDashedLine(8f, 6f, 0f)
    } else {
        axisLeft.setDrawGridLines(false)
    }
    axisLeft.setLabelCount(yLabels, false)
    axisLeft.textColor = labelColor
    val localeTag = Fmt.languageTag()
    axisLeft.valueFormatter = object : ValueFormatter() {
        override fun getFormattedValue(value: Float): String = compactEuro(value.toDouble(), localeTag, DisplayCurrency.symbol)
    }
}
