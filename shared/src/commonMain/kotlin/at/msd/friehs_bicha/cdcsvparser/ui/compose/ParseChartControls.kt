package at.msd.friehs_bicha.cdcsvparser.ui.compose

import at.msd.friehs_bicha.cdcsvparser.util.plusDays
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_spent_of_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_spent_vs_previous
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_cumulative_spent_cd
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_history_estimated_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_history_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_interval
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_intraday_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_intraday_note_window
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_net_worth_without_sheet_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_range_change
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_range_gain
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_show_values
import at.msd.friehs_bicha.cdcsvparser.shared.resources.chart_wallet_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profit_loss
import at.msd.friehs_bicha.cdcsvparser.shared.resources.invested_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_active
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_custom
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_five_years
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_one_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_one_week
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_one_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_six_months
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_three_months
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_two_years
import at.msd.friehs_bicha.cdcsvparser.shared.resources.range_ytd
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_bonus
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_net_worth
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_portfolio_value
import at.msd.friehs_bicha.cdcsvparser.shared.resources.series_spent
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spend_scope_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spend_scope_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.spend_scope_wallet
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_15m
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_6h
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_day
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_quarter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_week
import at.msd.friehs_bicha.cdcsvparser.shared.resources.timeframe_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.util.DAY_SECONDS
import at.msd.friehs_bicha.cdcsvparser.util.DisplayCurrency
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The series row: the "All" chip + the [offered] series; in All mode they
 * act as visibility toggles, tapping "All" again exits. The Σ toggle (spending
 * and money put in as running totals) rides the same row - disabled whenever
 * neither is visible. Wallet mode draws ONE line (the selected wallet's
 * valued balance): the aggregate series selection is meaningless there, so
 * the whole row is disabled ([enabled] = false) - the selection state itself
 * is untouched and comes back when the wallet scope is cleared. The row
 * scrolls horizontally: the chips do not fit a phone width, and a scroll
 * keeps each at its natural width.
 */
@Composable
internal fun ChartSeriesRow(
    /** The series the model can draw ([offeredSeries]). */
    offered: List<ChartSeries>,
    isAll: Boolean,
    allVisible: Set<ChartSeries>,
    selectedSeries: ChartSeries,
    spentCumulative: Boolean,
    enabled: Boolean,
    onAllClick: () -> Unit,
    onSeriesClick: (ChartSeries) -> Unit,
    onCumulativeClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .selectableGroup()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PanelChip(
            selected = if (enabled) isAll else false,
            enabled = enabled,
            onClick = onAllClick,
            label = stringResource(Res.string.series_all),
        )
        offered.forEach { series ->
            PanelChip(
                selected = if (enabled)
                    if (isAll) series in allVisible else selectedSeries == series
                else false,
                enabled = enabled,
                onClick = { onSeriesClick(series) },
                label = stringResource(series.labelRes),
            )
        }
        val flowVisible = if (isAll) allVisible.any { it.isFlow } else selectedSeries.isFlow
        PanelChip(
            selected = spentCumulative,
            enabled = flowVisible && enabled,
            onClick = onCumulativeClick,
            // The glyph is language-neutral; the localised name is the
            // accessibility label.
            label = "Σ",
            a11yLabel = stringResource(Res.string.chart_cumulative_spent_cd),
        )
    }
}

/**
 * The range row: one segmented row of the presets ([ChartRange.presets]),
 * Max last. A custom range (picked in the options sheet) deselects every
 * segment; a segment tap clears it.
 */
@Composable
internal fun ChartRangeRow(
    range: ChartRange,
    customRange: Pair<LocalDate, LocalDate>?,
    onPresetClick: (ChartRange) -> Unit,
    presets: List<ChartRange> = ChartRange.presets,
) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        presets.forEachIndexed { index, r ->
            SegmentedButton(
                selected = customRange == null && range == r,
                onClick = { onPresetClick(r) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = presets.size),
                // No check mark: six segments share a phone width.
                icon = {},
            ) {
                Text(stringResource(r.labelRes), maxLines = 1)
            }
        }
    }
}

/** The custom-range chip of the options sheet: its dates once set (tap again to change them). */
@Composable
internal fun ChartCustomRangeChip(customRange: Pair<LocalDate, LocalDate>?, onClick: () -> Unit) {
    PanelChip(
        selected = customRange != null,
        onClick = onClick,
        label = customRange?.let {
            stringResource(Res.string.range_active, shortDate(it.first), shortDate(it.second))
        } ?: stringResource(Res.string.range_custom),
    )
}

/**
 * The interval chip + its menu and the "show values" button. The interval
 * is the user's last pick (persisted, default DAY); a range pick keeps it.
 */
@Composable
internal fun ChartIntervalRow(
    timeFrame: TimeFrame,
    showValuesButton: Boolean,
    onFramePicked: (TimeFrame) -> Unit,
    onShowValues: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            AssistChip(
                onClick = { menuOpen = true },
                label = {
                    Text(stringResource(Res.string.chart_interval, stringResource(timeFrame.labelRes)))
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize),
                    )
                },
                modifier = Modifier.a11yTarget(),
            )
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                TimeFrame.menuOrder.forEach { frame ->
                    DropdownMenuItem(
                        text = { Text(stringResource(frame.labelRes)) },
                        onClick = {
                            menuOpen = false
                            onFramePicked(frame)
                        },
                        leadingIcon = if (frame == timeFrame) {
                            { Icon(Icons.Filled.Check, contentDescription = null) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (showValuesButton) {
            TextButton(
                onClick = onShowValues,
                modifier = Modifier.a11yTarget(),
            ) {
                Text(stringResource(Res.string.chart_show_values))
            }
        }
    }
}

/**
 * The notes between the controls and the chart: the price-history progress
 * ([historyLoading] = done to total, null = complete or not relevant) and,
 * on the intraday frames, the data window. The intraday frames only ever
 * show their data window (the range presets never restrict it further; the
 * CUSTOM range narrows it, and the note then names the actual span). The
 * note also names where the LEDGER data ends ([lastTxDate]); the price half
 * is live by construction. No ledger at all -> no note, same when the
 * narrowed window is empty (the chart's empty state explains itself).
 */
@Composable
internal fun ChartNotes(
    historyLoading: Pair<Int, Int>?,
    intradayFrame: IntradayFrame?,
    window: LongRange?,
    lastTxDate: LocalDate?,
    nowTsSec: Long,
) {
    if (historyLoading != null) {
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(Res.string.chart_history_loading, historyLoading.first, historyLoading.second),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (intradayFrame == null || window == null || lastTxDate == null) return
    val narrowed = window.first != intradayGridStart(nowTsSec, intradayFrame) ||
        window.last != nowTsSec
    Spacer(Modifier.height(6.dp))
    Text(
        text = if (narrowed) {
            // Window dates are the first window day and the last slot's day
            // (the end bound is exclusive - a day boundary or now, both
            // day-safe).
            stringResource(
                Res.string.chart_intraday_note_window,
                shortDate(LocalDate.fromEpochDays(window.first / DAY_SECONDS)),
                shortDate(LocalDate.fromEpochDays((window.last - 1) / DAY_SECONDS)),
                shortDate(lastTxDate),
            )
        } else {
            pluralStringResource(
                Res.plurals.chart_intraday_note,
                intradayFrame.windowDays,
                intradayFrame.windowDays,
                shortDate(lastTxDate),
            )
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The panel's placeholder where the chart would be (offline, no data). */
@Composable
internal fun ChartEmptyState(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 180.dp)
            .padding(vertical = 48.dp),
    )
}

/**
 * The touched bucket as the header's second line ("134.23 € · Dec 10, 2026";
 * fixed height, so nothing jumps while it shows). [series] names the hit
 * series in the "All" overlay; null in single mode.
 */
@Composable
internal fun ChartSelectionCaption(series: String?, point: ChartPoint?, timeFrame: TimeFrame) {
    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 20.dp)) {
        if (point == null) return@Box
        val prefix = series?.let { "$it  ·  " }.orEmpty()
        Text(
            text = prefix + formatAmountToString(point.value, 2, DisplayCurrency.symbol) +
                "  ·  ${bucketLabel(point.key, timeFrame)}",
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.align(Alignment.CenterStart),
        )
    }
}

/**
 * The change over the shown range under the chart's title: the amount and,
 * where it means something, the percentage (the value line's return).
 */
@Composable
internal fun ChartRangeChangeCaption(
    series: ChartSeries,
    change: ChartRangeChange?,
    spent: SpentComparison? = null,
    /** Keeps the comparisons' own line, also while a touched point has none. */
    comparesSpending: Boolean = false,
) {
    if (change == null) {
        Spacer(Modifier.height(if (comparesSpending) CAPTION_LINE * 2 else CAPTION_LINE))
        return
    }
    val amount = formatAmountToString(change.amount, 2, DisplayCurrency.symbol, true)
    val figure = change.fraction?.let { "$amount (${StringHelper.formatTrendPercent(it)})" } ?: amount
    // The first day that counts: the change starts from the close of the day before it.
    val since = bucketEndDay(change.fromKey)?.let { bucketLabel(it.plusDays(1).toString(), TimeFrame.DAY) } ?: change.fromKey
    Text(
        text = stringResource(
            if (series == ChartSeries.VALUE) Res.string.chart_range_gain else Res.string.chart_range_change,
            figure,
            since,
        ),
        style = MaterialTheme.typography.bodySmall.tabular(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.heightIn(min = CAPTION_LINE),
    )
    if (!comparesSpending) return
    Text(
        text = listOfNotNull(
            spent?.toPrevious?.let { stringResource(Res.string.chart_spent_vs_previous, StringHelper.formatTrendPercent(it)) },
            spent?.ofIncome?.let { stringResource(Res.string.chart_spent_of_income, Fmt.percent(it, 0)) },
        ).joinToString(" · "),
        style = MaterialTheme.typography.bodySmall.tabular(),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.heightIn(min = CAPTION_LINE),
    )
}

/** One line of the change's caption. */
private val CAPTION_LINE = 16.dp

/** The note under a chart whose leading buckets are estimated. */
@Composable
internal fun ChartEstimatedNote(series: ChartSeries? = null) {
    Spacer(Modifier.height(6.dp))
    Text(
        // The net-worth line's dashed part is no estimate: the balance sheet was not recorded yet.
        text = stringResource(
            if (series == ChartSeries.NET_WORTH) Res.string.chart_net_worth_without_sheet_note else Res.string.chart_history_estimated_note,
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * The wallet scope row (under the panel, the M3 segment-row precedent): the
 * aggregate chip(s) restore the aggregate view - one per part when both
 * crypto and securities are held ([partChoice]) - the rest are the ledger's
 * currencies (one per line of the wallet series). A securities chip shows
 * the shortened fund name from [walletNames], the ISIN in its a11y label.
 */
@Composable
internal fun ChartScopeRow(
    partChoice: Boolean,
    activePart: ChartPart,
    activeScope: String?,
    wallets: Collection<String>,
    walletNames: Map<String, String>,
    onPartClick: (ChartPart) -> Unit,
    onWalletClick: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .selectableGroup()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val partChips = if (partChoice) {
            listOf(
                ChartPart.ALL to Res.string.chart_wallet_total,
                ChartPart.CRYPTO to Res.string.wallets_part_crypto,
                ChartPart.SECURITIES to Res.string.wallets_part_securities,
            )
        } else {
            listOf(ChartPart.ALL to Res.string.chart_wallet_total)
        }
        partChips.forEach { (chipPart, label) ->
            PanelChip(
                selected = activeScope == null && activePart == chipPart,
                onClick = { onPartClick(chipPart) },
                label = stringResource(label),
            )
        }
        wallets.forEach { currency ->
            val name = walletNames[currency]
            PanelChip(
                selected = activeScope == currency,
                onClick = { onWalletClick(currency) },
                label = name?.let(Securities::shortName) ?: currency,
                a11yLabel = name?.let { "$it, $currency" },
            )
        }
    }
}

/** String resource for a series button (P/L reuses the card label). */
internal val ChartSeries.labelRes: StringResource
    get() = when (this) {
        ChartSeries.SPENT -> Res.string.series_spent
        ChartSeries.INVESTED -> Res.string.invested_label
        ChartSeries.VALUE -> Res.string.series_portfolio_value
        ChartSeries.PL -> Res.string.profit_loss
        ChartSeries.BONUS -> Res.string.series_bonus
        ChartSeries.NET_WORTH -> Res.string.series_net_worth
    }

/** String resource for a money-spent scope chip (mixed model). */
internal val SpendScope.labelRes: StringResource
    get() = when (this) {
        SpendScope.WALLET -> Res.string.spend_scope_wallet
        SpendScope.CARD -> Res.string.spend_scope_card
        SpendScope.BANK -> Res.string.spend_scope_bank
    }

/** String resource for an interval (the menu item and the chip label). */
internal val TimeFrame.labelRes: StringResource
    get() = when (this) {
        TimeFrame.WEEK -> Res.string.timeframe_week
        TimeFrame.MONTH -> Res.string.timeframe_month
        TimeFrame.QUARTER -> Res.string.timeframe_quarter
        TimeFrame.YEAR -> Res.string.timeframe_year
        TimeFrame.DAY -> Res.string.timeframe_day
        TimeFrame.HOURS_6 -> Res.string.timeframe_6h
        TimeFrame.MINUTES_15 -> Res.string.timeframe_15m
    }

internal val ChartRange.labelRes: StringResource
    get() = when (this) {
        ChartRange.ALL -> Res.string.range_all
        ChartRange.ONE_WEEK -> Res.string.range_one_week
        ChartRange.ONE_MONTH -> Res.string.range_one_month
        ChartRange.YEAR_TO_DATE -> Res.string.range_ytd
        ChartRange.THREE_MONTHS -> Res.string.range_three_months
        ChartRange.SIX_MONTHS -> Res.string.range_six_months
        ChartRange.ONE_YEAR -> Res.string.range_one_year
        ChartRange.TWO_YEARS -> Res.string.range_two_years
        ChartRange.FIVE_YEARS -> Res.string.range_five_years
    }

/** Device-locale short date (range button + active-range label). */
internal fun shortDate(date: LocalDate): String = DateFormats.shortDay(date)
