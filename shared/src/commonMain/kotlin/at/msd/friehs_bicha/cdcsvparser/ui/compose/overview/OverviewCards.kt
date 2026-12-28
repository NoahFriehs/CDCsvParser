package at.msd.friehs_bicha.cdcsvparser.ui.compose.overview

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.Instrument
import at.msd.friehs_bicha.cdcsvparser.app.SpendingLines
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.allocation_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_less
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_less_partial
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_more
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_more_partial
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_same
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_same_partial
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.overview_spending_top
import at.msd.friehs_bicha.cdcsvparser.shared.resources.performance_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.see_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.stocks_no_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.top_holdings_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_baseline_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_estimated_price
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AssetAvatar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardValueStyle
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CutText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.tabular
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.AllocationDonut
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.BaselinePriceLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.EstimatedPriceLabel
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.pnlText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings.trendColor
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.monthTitle
import at.msd.friehs_bicha.cdcsvparser.ui.nav.NetWorthViewModel
import at.msd.friehs_bicha.cdcsvparser.util.Fmt
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import org.jetbrains.compose.resources.stringResource

/** How many positions the Overview lists before "See all". */
const val TOP_HOLDINGS = 5

/**
 * The Overview's biggest positions: crypto and securities held at a value,
 * biggest first (outside bookkeeping wallets, cash and card wallets stay
 * out, like on the donut). A held position without a price yet stays in,
 * last, and reads "no price yet" instead of vanishing until it is priced.
 */
fun topHoldings(rows: List<WalletRow>, count: Int = TOP_HOLDINGS): List<WalletRow> =
    rows.filter {
        (it.part == WalletPart.CRYPTO || it.part == WalletPart.SECURITIES) &&
            !it.isOutside && (it.assetValue > 0.0 || it.unpriced)
    }
        .sortedByDescending { it.assetValue }
        .take(count)

@Composable
private fun OverviewCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = CardCorners,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) { content() }
    }
}

/** A card title row with an optional trailing text action. */
@Composable
private fun CardTitle(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null) {
            TextButton(onClick = onAction, modifier = Modifier.a11yTarget()) { Text(action) }
        } else {
            Spacer(Modifier.height(48.dp))
        }
    }
}

/** The Overview's Performance section: TWR, IRR, since, benchmark (the returns block). */
@Composable
fun PerformanceSection(
    returns: NetWorthViewModel.ReturnsState,
    selectedBenchmark: String,
    onBenchmarkPick: (Instrument) -> Unit,
    /** The price history still loads. */
    loading: Boolean = false,
) {
    Text(
        text = stringResource(Res.string.performance_title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
    )
    ReturnsBlock(
        returns = returns.metrics,
        firstDay = returns.firstDay,
        benchmark = returns.benchmark,
        benchmarkName = returns.benchmarkName,
        comparison = returns.comparison,
        estimatedBefore = returns.estimatedBefore,
        selectedBenchmark = selectedBenchmark,
        onBenchmarkPick = onBenchmarkPick,
        loading = loading,
    )
}

/** The biggest positions with their value and P/L; a row opens its detail, "See all" the Positions tab. */
@Composable
fun TopHoldingsCard(rows: List<WalletRow>, onRowClick: (Int) -> Unit, onSeeAll: () -> Unit) {
    Spacer(Modifier.height(16.dp))
    OverviewCard {
        CardTitle(stringResource(Res.string.top_holdings_title), stringResource(Res.string.see_all), onSeeAll)
        rows.forEach { row ->
            val name = row.title?.let(Securities::shortName) ?: row.name
            val pnl = pnlText(row)
            val value = if (row.unpriced) stringResource(Res.string.stocks_no_price) else row.assetValueText
            val baseline = if (row.baselinePrice) stringResource(Res.string.wallet_baseline_price)
            else if (row.priceEstimated) stringResource(Res.string.wallet_estimated_price) else null
            val a11y = listOfNotNull(name, value, baseline, pnl).joinToString(", ")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onRowClick(row.walletId) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics(mergeDescendants = true) { contentDescription = a11y },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AssetAvatar(
                    symbol = row.avatarSymbol,
                    colorKey = row.avatarKey,
                )
                CutText(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                )
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.rowValue()) {
                    Text(value, style = MaterialTheme.typography.bodyLarge.tabular())
                    if (row.baselinePrice) BaselinePriceLabel()
                    if (row.priceEstimated) EstimatedPriceLabel()
                    if (pnl != null) {
                        Text(
                            text = pnl,
                            style = MaterialTheme.typography.bodySmall.tabular(),
                            color = trendColor(row.pnlEur),
                        )
                    }
                }
            }
        }
    }
}

/** The allocation donut (the Holdings one, compact); tap = the Allocation tab. */
@Composable
fun AllocationCard(rows: List<WalletRow>, onOpen: () -> Unit) {
    Spacer(Modifier.height(16.dp))
    OverviewCard {
        CardTitle(stringResource(Res.string.allocation_title), stringResource(Res.string.see_all), onOpen)
        AllocationDonut(rows = rows, modifier = Modifier.padding(horizontal = 8.dp))
    }
}

/** This month's spending at a glance; tap = Spending. */
@Composable
fun SpendingSummaryCard(glance: SpendingLines.MonthGlance, onOpen: () -> Unit) {
    // Locale captured once per composition (a per-app locale switch recreates the activity).
    val localeTag = remember { Fmt.languageTag() }
    val monthName = monthTitle(glance.month, localeTag)
    val delta = glance.deltaEur?.let { d ->
        when {
            d > 0.005 -> stringResource(if (glance.partial) Res.string.overview_spending_more_partial else Res.string.overview_spending_more, formatAmountToString(d))
            d < -0.005 -> stringResource(if (glance.partial) Res.string.overview_spending_less_partial else Res.string.overview_spending_less, formatAmountToString(-d))
            else -> stringResource(if (glance.partial) Res.string.overview_spending_same_partial else Res.string.overview_spending_same)
        }
    }
    val top = glance.topCategory?.let { stringResource(Res.string.overview_spending_top, stringResource(categoryLabelRes(it))) }
    Spacer(Modifier.height(16.dp))
    Card(
        modifier = Modifier.fillMaxWidth().clip(CardCorners).clickable(onClick = onOpen),
        shape = CardCorners,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(Res.string.overview_spending_title, monthName),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatAmountToString(glance.totalEur),
                style = CardValueStyle,
                modifier = Modifier.padding(top = 8.dp),
            )
            listOfNotNull(delta, top).takeIf { it.isNotEmpty() }?.let {
                Text(
                    text = it.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}
