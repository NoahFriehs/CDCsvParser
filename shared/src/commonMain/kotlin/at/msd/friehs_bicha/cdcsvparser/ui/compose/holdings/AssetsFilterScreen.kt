package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.all_transactions_regarding
import at.msd.friehs_bicha.cdcsvparser.shared.resources.choose_asset
import at.msd.friehs_bicha.cdcsvparser.shared.resources.invested_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_annualized
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_returns_since
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no_internet_connection
import at.msd.friehs_bicha.cdcsvparser.shared.resources.position_avg_cost
import at.msd.friehs_bicha.cdcsvparser.shared.resources.position_chart_legend
import at.msd.friehs_bicha.cdcsvparser.shared.resources.position_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.position_today
import at.msd.friehs_bicha.cdcsvparser.shared.resources.prices_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.prices_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.profit_loss
import at.msd.friehs_bicha.cdcsvparser.shared.resources.rewards_earned
import at.msd.friehs_bicha.cdcsvparser.shared.resources.value_unknown
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_entered_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_incomplete_history
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_returns_line
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_security_subtitle
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_transactions
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_value_chart_a11y
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartRange
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.ChartRangeRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AssetAvatar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.HintIconButton
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.sectionCardColors
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.tabular
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendDownColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendUpColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.OfflinePriceNoteText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.overview.returnText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.transactions.TransactionList
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotHolding
import at.msd.friehs_bicha.cdcsvparser.ui.display.PositionFacts
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.UNKNOWN_VALUE
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.investedLine
import at.msd.friehs_bicha.cdcsvparser.ui.display.markerIndexes
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Asset filter screen (Compose): per-wallet aggregates above the
 * wallet's transactions. The wallet list + value map come from
 * WalletsViewModel/CoreService (same R.id-keyed contract as the parse
 * screen); the transaction list is the shared Compose list component.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssetsFilterScreen(
    wallets: List<WalletRow>,
    selectedWallet: WalletRow?,
    onWalletSelected: (walletId: Int) -> Unit,
    /** Typed wallet display state; a null field = hidden row. */
    assets: WalletAssets,
    walletTransactions: List<TransactionRow>,
    onRowClick: (id: Int) -> Unit,
    /** The selected wallet's TWR / IRR and the first day they cover; null = none (fiat, card, no prices). */
    returns: Pair<ReturnsMetrics, LocalDate>? = null,
    /** The wallet's value per day (each day at its price); empty = no chart. */
    valuePoints: List<Pair<LocalDate, Double>> = emptyList(),
    /** Price, average cost and today's change of the position. */
    facts: PositionFacts? = null,
    /** What was paid in or taken out per day (the dashed Invested line). */
    investedFlows: List<Pair<LocalDate, Double>> = emptyList(),
    /** The wallet holds rewards (the Rewards figure shows only then). */
    hasRewards: Boolean = true,
    /** Where the position's amount lies; empty = not known, or nowhere any more. */
    places: List<DepotHolding> = emptyList(),
    /** Opened from a depot: the choice between it and the whole position; null = no choice. */
    depotScope: DepotScope? = null,
    /** The way to a price alert on the position; null = it takes none. */
    alert: (@Composable () -> Unit)? = null,
) {
    // Kept over a visit to one of the trades.
    var range by rememberSaveable { mutableStateOf(ChartRange.ALL) }
    val shownPoints = remember(valuePoints, range) {
        val start = range.startDate(LocalDate.now())
        if (start == null) valuePoints else valuePoints.filter { it.first >= start }.ifEmpty { valuePoints }
    }
    val tradeDays = remember(walletTransactions) { walletTransactions.mapNotNull { it.day } }
    val extras = WalletChartExtras(
        invested = remember(shownPoints, investedFlows) {
            investedFlows.takeIf { it.isNotEmpty() }?.let { investedLine(shownPoints, it) }
        },
        markers = remember(shownPoints, tradeDays) { markerIndexes(shownPoints, tradeDays) },
        investedColor = MaterialTheme.colorScheme.secondary,
        markerColor = MaterialTheme.colorScheme.tertiary,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        // The summary scrolls away with the rows: the list always gets the screen.
        TransactionList(
            rows = walletTransactions,
            onRowClick = onRowClick,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            header = {
                // Always added: Back restores the list by index.
                item {
                    depotScope?.let {
                        val part = selectedWallet?.part
                        DepotScopeChips(it, holding = part == WalletPart.CRYPTO || part == WalletPart.SECURITIES)
                    }
                }
                selectedWallet?.let { wallet ->
                    item {
                        WalletHeader(
                            wallet = wallet,
                            assets = assets,
                            facts = facts,
                            hasRewards = hasRewards,
                            wallets = wallets,
                            onWalletSelected = onWalletSelected,
                            alert = alert,
                        )
                    }
                }
                // Always added, empty until loaded: Back restores the list by index, so none may come in above the rows later.
                item {
                    if (valuePoints.size >= 2) {
                        WalletValueChart(
                            points = shownPoints,
                            lineColor = MaterialTheme.colorScheme.primary,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            gridColor = MaterialTheme.colorScheme.outlineVariant,
                            a11yDescription = stringResource(Res.string.wallet_value_chart_a11y),
                            extras = extras,
                            // A trade dot opens that day's trade (the list keeps every row).
                            onMarkerTap = { day -> walletTransactions.firstOrNull { it.day == day }?.let { onRowClick(it.id) } },
                        )
                        if (extras.invested != null) ChartLegendLine()
                        ChartRangeRow(range = range, customRange = null, onPresetClick = { range = it })
                    }
                }
                item {
                    returns?.let { (metrics, firstDay) -> ReturnsLine(metrics, firstDay) }
                }
                item { PlacesCard(places, isSecurity = selectedWallet?.part == WalletPart.SECURITIES) }
                // Entered cash has no rows to list.
                selectedWallet?.takeIf { !it.enteredCash }?.let { wallet ->
                    item {
                        Text(
                            text = stringResource(Res.string.all_transactions_regarding, wallet.title ?: wallet.name),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                }
            },
        )
    }
}

/**
 * The position at a glance: the avatar, the quantity and the value (a tap on
 * the switcher picks another wallet), then price, average cost and today's
 * change, then what was paid in with the profit where that means something
 * (not for cash or card) and the rewards when there are any.
 */
@Composable
private fun WalletHeader(
    wallet: WalletRow,
    assets: WalletAssets,
    facts: PositionFacts?,
    hasRewards: Boolean,
    wallets: List<WalletRow>,
    onWalletSelected: (Int) -> Unit,
    alert: (@Composable () -> Unit)?,
) {
    var switcherOpen by remember { mutableStateOf(false) }
    Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssetAvatar(
                    symbol = wallet.avatarSymbol,
                    colorKey = wallet.avatarKey,
                )
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        text = when {
                            wallet.part == WalletPart.SECURITIES -> stringResource(
                                Res.string.wallet_security_subtitle, wallet.name,
                                StringHelper.formatAmountToString(wallet.amountValue, 6, ""),
                            )
                            wallet.enteredCash -> stringResource(Res.string.wallet_entered_cash)
                            wallet.isCard -> pluralStringResource(Res.plurals.wallet_transactions, wallet.transactionCount, wallet.transactionCount)
                            else -> wallet.amountText
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(wallet.assetValueText, style = MaterialTheme.typography.headlineSmall)
                    if (wallet.baselinePrice) BaselinePriceLabel()
                    if (wallet.priceEstimated) EstimatedPriceLabel()
                    if (wallet.incompleteHistory) {
                        Text(
                            stringResource(Res.string.wallet_incomplete_history),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                alert?.invoke()
                if (wallets.size > 1) {
                    Box {
                        HintIconButton(stringResource(Res.string.choose_asset), onClick = { switcherOpen = true }) {
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = stringResource(Res.string.choose_asset))
                        }
                        DropdownMenu(expanded = switcherOpen, onDismissRequest = { switcherOpen = false }) {
                            wallets.forEach { other ->
                                DropdownMenuItem(
                                    text = { Text(other.title ?: other.name) },
                                    onClick = {
                                        onWalletSelected(other.walletId)
                                        switcherOpen = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
            val holding = wallet.part == WalletPart.CRYPTO || wallet.part == WalletPart.SECURITIES
            if (facts != null && holding) {
                // A figure from an estimate is one, too.
                val priceMark = if (wallet.priceEstimated) APPROX_PREFIX else ""
                val costMark = if (wallet.costEstimated) APPROX_PREFIX else ""
                Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    FactBlock(stringResource(Res.string.position_price), facts.priceEur?.let { priceMark + StringHelper.formatPrice(it) }, Modifier.weight(1f))
                    FactBlock(stringResource(Res.string.position_avg_cost), facts.avgCostEur?.let { costMark + StringHelper.formatPrice(it) }, Modifier.weight(1f))
                    FactBlock(
                        stringResource(Res.string.position_today),
                        facts.dayChange?.let { priceMark + StringHelper.formatTrendPercent(it) },
                        Modifier.weight(1f),
                        valueColor = facts.dayChange?.let { trendColor(it) },
                    )
                }
            }
            val pnl = wallet.pnlEur
            if (pnl != null || wallet.costUnknown) {
                val unknown = stringResource(Res.string.value_unknown)
                val approx = if (wallet.costEstimated) APPROX_PREFIX else ""
                Row(modifier = Modifier.fillMaxWidth()) {
                    ValueBlock(
                        stringResource(Res.string.invested_label),
                        if (wallet.costUnknown) unknown else approx + StringHelper.formatAmountToString(wallet.costEur),
                        Modifier.weight(1f),
                    )
                    ValueBlock(
                        stringResource(Res.string.profit_loss),
                        if (pnl == null) {
                            unknown
                        } else {
                            (if (wallet.priceEstimated) APPROX_PREFIX else approx) + StringHelper.formatAmountToString(pnl, 2, "€", true) +
                                (wallet.percentText?.let { "\n$it" } ?: "")
                        },
                        Modifier.weight(1f),
                        valueColor = when {
                            pnl == null -> null
                            pnl > 0.0 -> trendUpColor()
                            pnl < 0.0 -> trendDownColor()
                            else -> null
                        },
                    )
                    displayAssetValue(assets.rewards)?.takeIf { wallet.part == WalletPart.CRYPTO && hasRewards }?.let {
                        ValueBlock(stringResource(Res.string.rewards_earned), it, Modifier.weight(1f))
                    }
                }
            }
            assets.offlineNote?.let { OfflinePriceNoteText(it, Modifier.padding(top = 4.dp)) }
        }
    }
}

/** One fact of the facts row: a small label over the figure ("–" when unknown). */
@Composable
private fun FactBlock(label: String, value: String?, modifier: Modifier = Modifier, valueColor: Color? = null) {
    Column(modifier = modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value ?: UNKNOWN_VALUE,
            style = MaterialTheme.typography.bodyLarge.tabular(),
            color = valueColor ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** The key under the chart: the solid value line, the dashed Invested, the dots = trades. */
@Composable
private fun ChartLegendLine() {
    Text(
        text = stringResource(Res.string.position_chart_legend),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** The wallet's TWR and IRR, total and per year (the net-worth screen explains them). */
@Composable
private fun ReturnsLine(metrics: ReturnsMetrics, firstDay: LocalDate) {
    val perYear = stringResource(Res.string.networth_returns_annualized)
    fun percent(total: Double?, yearly: Double?): String = returnText(total, yearly, perYear) ?: UNKNOWN_VALUE
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(
            text = stringResource(Res.string.wallet_returns_line, percent(metrics.twrAbsolute, metrics.twrAnnualized), percent(metrics.mwrAbsolute, metrics.mwrAnnualized)),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = pluralStringResource(
                Res.plurals.networth_returns_since, metrics.spanDays, DateFormats.day(firstDay), metrics.spanDays,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ValueBlock(label: String, value: String?, modifier: Modifier = Modifier, valueColor: Color? = null) {
    // Left like the facts above, in the same three columns.
    Column(modifier = modifier.padding(top = 6.dp, bottom = 6.dp, end = 8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (value != null) {
            Text(
                // An amount and its currency stay on one line; a long one gets smaller instead.
                text = value.replace(' ', '\u00A0'),
                style = MaterialTheme.typography.titleMedium.tabular(),
                fontWeight = FontWeight.Bold,
                maxLines = value.count { it == '\n' } + 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 16.sp),
                color = valueColor ?: MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun displayAssetValue(raw: String?): String? {
    if (raw == null) return null
    return when (raw) {
        // Same raw-token mapping as the overview screen.
        "no internet connection" -> stringResource(Res.string.no_internet_connection)
        "prices loading" -> stringResource(Res.string.prices_loading)
        WalletAssets.PRICES_BUSY -> stringResource(Res.string.prices_busy)
        else -> raw
    }
}
