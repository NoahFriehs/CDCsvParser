package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_slice
import at.msd.friehs_bicha.cdcsvparser.shared.resources.a11y_donut_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no_allocation_data
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.donutSlices
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.PercentFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Wallet view screen (Compose): allocation donut (MPAndroidChart via
 * AndroidView, decision #4), search + sort controls and the wallet list.
 * Search/sort state stays in WalletsViewModel; this file renders and
 * forwards input.
 */

private val CHART_COLOR_RES = listOf(
    R.color.primary, R.color.secondary, R.color.tertiary,
    R.color.primary_container, R.color.secondary_container, R.color.tertiary_container,
    R.color.on_primary_container, R.color.on_secondary_container, R.color.on_tertiary_container,
    R.color.on_surface_variant,
)

/**
 * The allocation donut. Empty state is plain text, not the chart library
 * default (as before).
 */
@Composable
fun AllocationDonut(rows: List<WalletRow>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    // The donut follows the card scope: outside wallets and the internal
    // fiat buffer stay out of the donut - see donutSlices().
    val sliceable = donutSlices(rows)
    if (sliceable.isEmpty()) {
        Text(
            text = stringResource(Res.string.no_allocation_data),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 24.dp),
        )
        return
    }
    val total = sliceable.sumOf { it.assetValue }
    // Non-graphical data path: the slice summary (top 5 + the rest) is
    // announced on the chart node; built from the same sorted data the
    // pie entries below draw.
    val donutStatsLocal = donutStats(sliceable.map { it.name to it.assetValue }, 5)
    // Composable string calls outside lambdas (@Composable can't run inside
    // a buildString/joinToString lambda) - at most 5 slices, a loop is fine.
    val sliceTexts = ArrayList<String>(donutStatsLocal.top.size)
    for (slice in donutStatsLocal.top) {
        sliceTexts.add(
            stringResource(Res.string.a11y_donut_slice, slice.name, "${(slice.share * 100).roundToInt()}%"),
        )
    }
    val donutA11y = stringResource(Res.string.a11y_donut_label) + ": " +
        sliceTexts.joinToString(", ") +
        (if (donutStatsLocal.moreCount > 0) {
            " " + pluralStringResource(Res.plurals.a11y_donut_more, donutStatsLocal.moreCount, donutStatsLocal.moreCount)
        } else "") +
        stringResource(Res.string.a11y_donut_total, formatAmountToString(total))
    // Entries (and the legend that follows their order) go by allocation:
    // biggest slice first.
    val entries = sliceable
        .sortedByDescending { it.assetValue }
        .map { PieEntry(it.assetValue.toFloat(), it.name) }
    val colors = CHART_COLOR_RES.map { ContextCompat.getColor(context, it) }

    // MPAndroidChart legend text defaults to a light-mode
    // color; theme it from the Compose scheme (same as the line chart).
    val legendColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant)
    // The library's hole default is WHITE - a light disc in dark mode.
    val holeColor = toArgbInt(MaterialTheme.colorScheme.background)
    AndroidView(
        factory = { ctx ->
            PieChart(ctx).apply {
                description.isEnabled = false
                setUsePercentValues(true)
                setDrawHoleEnabled(true)
                holeRadius = 62f
                setHoleColor(holeColor)
                // The library's default transparent-circle color is a white
                // halo - invisible/ugly on the dark surface.
                setTransparentCircleRadius(68f)
                setTransparentCircleColor(android.graphics.Color.TRANSPARENT)
                legend.verticalAlignment =
                    com.github.mikephil.charting.components.Legend.LegendVerticalAlignment.BOTTOM
                legend.horizontalAlignment =
                    com.github.mikephil.charting.components.Legend.LegendHorizontalAlignment.CENTER
                legend.orientation =
                    com.github.mikephil.charting.components.Legend.LegendOrientation.HORIZONTAL
                legend.setForm(com.github.mikephil.charting.components.Legend.LegendForm.CIRCLE)
                legend.textColor = legendColor
                setRotationEnabled(false)
                setHighlightPerTapEnabled(false)
                setNoDataText("")
                setNoDataTextColor(android.graphics.Color.TRANSPARENT)
                // Slice summary on the view itself (the non-graphical data
                // path - the line charts do the same).
                contentDescription = donutA11y
                // Reduced motion: see LineChart.applyChartState - the 3.1.0
                // pie has no implicit animation (and this app never calls an
                // animate* method), so it is static under the system's
                // "remove animations" setting.
            }
        },
        update = { chart ->
            chart.followPrivacy()
            val dataSet = PieDataSet(entries, "")
            dataSet.colors = colors.toMutableList()
            dataSet.valueTextSize = 11f
            // hide labels on small slices so they do not overlap
            dataSet.valueFormatter = object : ValueFormatter() {
                private val percent = PercentFormatter(chart)
                override fun getFormattedValue(value: Float): String {
                    val share = if (total > 0) value.toDouble() / total else 0.0
                    return if (share >= 0.03) percent.getFormattedValue(value) else ""
                }
            }
            chart.setDrawEntryLabels(false) // the legend names the slices
            val data = PieData(dataSet)
            data.setDrawValues(true)
            chart.data = data
            // The display currency, like the a11y description of the same chart.
            chart.setCenterText(if (total > 0) formatAmountToString(total, 0) else "")
            chart.setCenterTextSize(16f)
            chart.setCenterTextColor(ContextCompat.getColor(chart.context, R.color.on_surface))
            chart.contentDescription = donutA11y
            chart.invalidate()
        },
        modifier = modifier
            .fillMaxWidth()
            .height(170.dp),
    )
}
