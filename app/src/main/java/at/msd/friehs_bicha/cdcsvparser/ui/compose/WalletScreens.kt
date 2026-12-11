package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.PartSummary
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.donutSlices
import at.msd.friehs_bicha.cdcsvparser.ui.nav.ScrollToTopOnReselect
import at.msd.friehs_bicha.cdcsvparser.ui.nav.TopTab
import at.msd.friehs_bicha.cdcsvparser.util.PreferenceHelper
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import com.github.mikephil.charting.charts.PieChart
import com.github.mikephil.charting.data.PieData
import com.github.mikephil.charting.data.PieDataSet
import com.github.mikephil.charting.data.PieEntry
import com.github.mikephil.charting.formatter.PercentFormatter
import com.github.mikephil.charting.formatter.ValueFormatter
import kotlin.math.roundToInt

/**
 * Wallet view screen (Compose): allocation donut (MPAndroidChart via
 * AndroidView, decision #4), search + sort controls and the wallet list.
 * Search/sort state stays in WalletsViewModel; this file renders and
 * forwards input.
 */

// region donut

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
            text = stringResource(R.string.no_allocation_data),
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
            stringResource(R.string.a11y_donut_slice, slice.name, "${(slice.share * 100).roundToInt()}%"),
        )
    }
    val donutA11y = stringResource(R.string.a11y_donut_label) + ": " +
        sliceTexts.joinToString(", ") +
        (if (donutStatsLocal.moreCount > 0) {
            " " + pluralStringResource(R.plurals.a11y_donut_more, donutStatsLocal.moreCount, donutStatsLocal.moreCount)
        } else "") +
        stringResource(R.string.a11y_donut_total, formatAmountToString(total))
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

// endregion

// region list

@Composable
private fun WalletRowView(row: WalletRow, onClick: () -> Unit) {
    val context = LocalContext.current
    // The outside wallet (coins moved out of the app) shares the
    // currency name with the app wallet: mark it, or two rows read alike.
    val name = row.title ?: row.name
    val displayName = if (row.isOutside) stringResource(R.string.wallet_outside_name, name) else name
    val subtitle = when (row.part) {
        WalletPart.SECURITIES -> stringResource(R.string.wallet_security_subtitle, row.name, formatAmountToString(row.amountValue, 6, ""))
        WalletPart.CARD -> pluralStringResource(R.plurals.wallet_payments, row.transactionCount, row.transactionCount)
        else -> row.amountText + " · " +
            pluralStringResource(R.plurals.wallet_transactions, row.transactionCount, row.transactionCount)
    }
    val approx = if (row.costEstimated) APPROX_PREFIX else ""
    val pnl = if (row.costUnknown) {
        stringResource(R.string.value_unknown)
    } else {
        row.pnlEur?.let { p -> approx + formatAmountToString(p, 2, "€", true) + (row.percentText?.let { " · $it" } ?: "") }
    }
    // One a11y node per row: merge all the sub-labels into a single clean
    // description instead of a stream of fragments.
    val baseline = if (row.baselinePrice) stringResource(R.string.wallet_baseline_price)
    else if (row.priceEstimated) stringResource(R.string.wallet_estimated_price) else null
    val rowA11y = listOfNotNull(displayName, subtitle, row.assetValueText, baseline, pnl).joinToString(", ") +
        if (row.incompleteHistory) " (" + stringResource(R.string.wallet_incomplete_history) + ")" else ""
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = rowA11y },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AssetAvatar(
                symbol = if (row.part == WalletPart.SECURITIES) name.take(2) else row.currencyType,
                colorKey = row.currencyType,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (row.unpriced) stringResource(R.string.stocks_no_price) else row.assetValueText,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                )
                if (row.baselinePrice) BaselinePriceLabel()
                if (row.priceEstimated) EstimatedPriceLabel()
                if (pnl != null) {
                    Text(
                        text = pnl,
                        color = trendColor(context, row.pnlEur),
                        style = MaterialTheme.typography.bodySmall.tabular(),
                    )
                }
            }
        }
        // Incomplete history: the negative balance comes from a partial
        // export (missing early rows), not from a loss - the footnote says
        // so right at the number (isIncompleteHistory on the row model).
        if (row.incompleteHistory) {
            Text(
                text = stringResource(R.string.wallet_incomplete_history),
                style = MaterialTheme.typography.bodySmall,
                color = Color(ContextCompat.getColor(context, R.color.trend_negative)),
                modifier = Modifier.padding(start = 64.dp, end = 12.dp, top = 2.dp),
            )
        }
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(start = 64.dp, top = 10.dp),
        )
    }
}

@Composable
internal fun trendColor(context: android.content.Context, value: Double?): Color = when {
    value == null || value == 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
    value > 0.0 -> Color(ContextCompat.getColor(context, R.color.trend_positive))
    else -> Color(ContextCompat.getColor(context, R.color.trend_negative))
}

private fun partLabel(part: WalletPart): Int = when (part) {
    WalletPart.CRYPTO -> R.string.wallets_part_crypto
    WalletPart.SECURITIES -> R.string.wallets_part_securities
    WalletPart.CARD -> R.string.wallets_part_card
    WalletPart.CASH -> R.string.wallets_part_cash
}

/** The part's totals: value, and cost + profit where they mean something. */
@Composable
private fun PartSummaryCard(summary: PartSummary, onOpenSpending: () -> Unit) {
    val context = LocalContext.current
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(partLabel(summary.part)), style = MaterialTheme.typography.labelLarge)
            Text(formatAmountToString(summary.valueEur), style = MaterialTheme.typography.headlineSmall.tabular())
            if (summary.costUnknown) {
                Text(
                    stringResource(
                        R.string.wallets_cost_and_pnl,
                        stringResource(R.string.value_unknown),
                        stringResource(R.string.value_unknown),
                    ),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                )
                Text(
                    stringResource(R.string.prices_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.costEur != null && summary.pnlEur != null) {
                Text(
                    stringResource(
                        R.string.wallets_cost_and_pnl,
                        (if (summary.costEstimated) APPROX_PREFIX else "") + formatAmountToString(summary.costEur),
                        (if (summary.costEstimated) APPROX_PREFIX else "") + formatAmountToString(summary.pnlEur, 2, "€", true) +
                            (summary.pnlPercent?.let { " · " + formatAmountToString(it, 2, "%", true) } ?: ""),
                    ),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = trendColor(context, summary.pnlEur),
                )
            }
            when (summary.part) {
                WalletPart.CASH -> Text(
                    // A negative buffer is EUR the export shows spent but never
                    // arriving: net worth counts it as 0, so say so here.
                    stringResource(
                        if (summary.valueEur < 0.0) R.string.wallets_cash_negative_note else R.string.wallets_cash_note,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                WalletPart.CARD -> TextButton(onClick = onOpenSpending, modifier = Modifier.a11yTarget()) {
                    Text(stringResource(R.string.wallets_open_spending))
                }
                else -> Unit
            }
        }
    }
}

// endregion

// region screen

@OptIn(ExperimentalMaterial3Api::class)
/** From this many positions in a part the search field stands open. */
private const val SEARCH_FIELD_MIN_ROWS = 8

@Composable
fun WalletViewScreen(
    rows: List<WalletRow>,
    allRows: List<WalletRow>,
    summaries: List<PartSummary>,
    part: WalletPart,
    onPartChanged: (WalletPart) -> Unit,
    hasOutside: Boolean,
    outsideShown: Boolean,
    onOutsideShown: (Boolean) -> Unit,
    sortKey: Int,
    sortDirection: Int,
    onWalletClick: (walletId: Int) -> Unit,
    onSearchChanged: (String) -> Unit,
    onSortKeySelected: (Int) -> Unit,
    onSortDirectionSelected: (Int) -> Unit,
    onOpenSpending: () -> Unit = {},
) {
    var search by remember { mutableStateOf("") }
    // A short list needs no standing search field: an icon opens it.
    var searchOpen by remember { mutableStateOf(false) }
    val showSearch = searchOpen || search.isNotEmpty() ||
        allRows.count { it.part == part && !it.isOutside } >= SEARCH_FIELD_MIN_ROWS
    var sortKeyExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var allocationOpen by remember { mutableStateOf(PreferenceHelper.getAllocationExpanded(context)) }
    val holdings = part == WalletPart.CRYPTO || part == WalletPart.SECURITIES

    val sortValues = listOf(
        stringResource(R.string.sort_amount),
        stringResource(R.string.sort_amount_asset),
        stringResource(R.string.sort_percent),
        stringResource(R.string.sort_transactions),
    )
    val directions = listOf(
        stringResource(R.string.sort_desc),
        stringResource(R.string.sort_asc),
    )

    val listState = rememberLazyListState()
    ScrollToTopOnReselect(TopTab.HOLDINGS, listState)
    Scaffold { padding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
        ) {
            item {
                // Overview -> drill-down: the header block springs in with the
                // spatial reveal; the list below stays put (static under
                // reduce motion).
                SpatialReveal {
                    if (summaries.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            summaries.forEach { s ->
                                FilterChip(
                                    selected = s.part == part,
                                    onClick = { onPartChanged(s.part) },
                                    label = { Text(stringResource(partLabel(s.part)) + " · " + formatAmountToString(s.valueEur)) },
                                    modifier = Modifier.a11yTarget(),
                                )
                            }
                        }
                    }
                    summaries.firstOrNull { it.part == part }?.let { PartSummaryCard(it, onOpenSpending) }
                    // Filter, sort key and direction share one row, so the
                    // list starts high on the screen.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (showSearch) {
                            TextField(
                                value = search,
                                onValueChange = { search = it; onSearchChanged(it) },
                                placeholder = { Text(stringResource(R.string.filter_coin_list)) },
                                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(28.dp),
                                colors = TextFieldDefaults.colors(
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            IconButton(onClick = { searchOpen = true }) {
                                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.filter_coin_list))
                            }
                            Spacer(Modifier.weight(1f))
                        }
                        // One chip says how the list is sorted and opens every list option.
                        Box {
                            FilterChip(
                                selected = sortKeyExpanded,
                                onClick = { sortKeyExpanded = true },
                                label = { Text(sortValues[sortKey] + if (sortDirection == 0) " ↓" else " ↑") },
                                modifier = Modifier.a11yTarget(),
                            )
                            DropdownMenu(
                                expanded = sortKeyExpanded,
                                onDismissRequest = { sortKeyExpanded = false },
                            ) {
                                sortValues.forEachIndexed { index, label ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        leadingIcon = if (index == sortKey) {
                                            { Icon(Icons.Filled.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            if (index != sortKey) onSortKeySelected(index)
                                            sortKeyExpanded = false
                                        },
                                    )
                                }
                                HorizontalDivider()
                                // 0 = descending, 1 = ascending (the view model's index).
                                directions.forEachIndexed { index, label ->
                                    DropdownMenuItem(
                                        text = { Text(label) },
                                        leadingIcon = if (index == sortDirection) {
                                            { Icon(Icons.Filled.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            if (index != sortDirection) onSortDirectionSelected(index)
                                            sortKeyExpanded = false
                                        },
                                    )
                                }
                                if (hasOutside) {
                                    HorizontalDivider()
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.wallets_show_outside)) },
                                        leadingIcon = { Checkbox(checked = outsideShown, onCheckedChange = null) },
                                        onClick = {
                                            onOutsideShown(!outsideShown)
                                            sortKeyExpanded = false
                                        },
                                    )
                                }
                            }
                        }
                    }

                    // The donut folds away (remembered): the list is the point
                    // here. Holdings only: card and cash have no allocation.
                    if (holdings) Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clickable {
                                allocationOpen = !allocationOpen
                                PreferenceHelper.setAllocationExpanded(context, allocationOpen)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            if (allocationOpen) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                        )
                        Text(
                            text = stringResource(R.string.allocation_title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                    if (allocationOpen && holdings) {
                        AllocationDonut(rows = allRows.filter { it.part == part && !it.isOutside })
                    }
                }
            }
            items(rows, key = { it.walletId }) { row ->
                WalletRowView(row) { onWalletClick(row.walletId) }
            }
        }
    }
}

// endregion

/** Under a security valued at onvista's fallback quote: Yahoo was unavailable, the price is an estimate. */
@Composable
internal fun EstimatedPriceLabel() {
    Text(
        text = stringResource(R.string.wallet_estimated_price),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Under a value priced from the app's baseline table: the coin gets no live price (a namesake ticker). */
@Composable
internal fun BaselinePriceLabel() {
    Text(
        text = stringResource(R.string.wallet_baseline_price),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
