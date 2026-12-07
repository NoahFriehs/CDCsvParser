package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import java.time.LocalDate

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
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var range by remember { mutableStateOf(ChartRange.ALL) }
    val shownPoints = remember(valuePoints, range) {
        val start = range.startDate(LocalDate.now())
        if (start == null) valuePoints else valuePoints.filter { !it.first.isBefore(start) }.ifEmpty { valuePoints }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        // The wallet's name is the screen's heading; a tap switches wallets.
        Box(modifier = Modifier.padding(top = 8.dp)) {
            Row(
                modifier = Modifier
                    .clickable(enabled = wallets.size > 1) { expanded = true }
                    .padding(vertical = 4.dp)
                    .a11yTarget(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = selectedWallet?.let { it.title ?: it.name }.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (wallets.size > 1) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = stringResource(R.string.choose_asset),
                    )
                }
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
            ) {
                wallets.forEach { wallet ->
                    DropdownMenuItem(
                        text = { Text(wallet.title ?: wallet.name) },
                        onClick = {
                            onWalletSelected(wallet.walletId)
                            expanded = false
                        },
                    )
                }
            }
        }

        // The summary scrolls away with the rows: the list always gets the screen.
        TransactionList(
            rows = walletTransactions,
            onRowClick = onRowClick,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            header = {
                selectedWallet?.let { wallet ->
                    item { WalletHeader(wallet, assets) }
                }
                if (valuePoints.size >= 2) {
                    item {
                        WalletValueChart(
                            points = shownPoints,
                            lineColor = toArgbInt(MaterialTheme.colorScheme.primary),
                            labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant),
                            gridColor = toArgbInt(MaterialTheme.colorScheme.outlineVariant),
                            a11yDescription = stringResource(R.string.wallet_value_chart_a11y),
                        )
                        Row(
                            modifier = Modifier
                                .selectableGroup()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ChartRange.entries.forEach { r ->
                                PanelChip(selected = range == r, onClick = { range = r }, label = stringResource(r.labelRes))
                            }
                        }
                    }
                }
                returns?.let { (metrics, firstDay) ->
                    item { ReturnsLine(metrics, firstDay) }
                }
                selectedWallet?.let { wallet ->
                    item {
                        Text(
                            text = stringResource(R.string.all_transactions_regarding, wallet.title ?: wallet.name),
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
 * The wallet at a glance: its name (a security's fund name, the ISIN and
 * units below), the value, and what was paid in with the profit where that
 * means something (not for cash or card).
 */
@Composable
private fun WalletHeader(wallet: WalletRow, assets: WalletAssets) {
    val context = LocalContext.current
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = when (wallet.part) {
                    WalletPart.SECURITIES -> stringResource(
                        R.string.wallet_security_subtitle, wallet.name,
                        StringHelper.formatAmountToString(wallet.amountValue, 6, ""),
                    )
                    WalletPart.CARD -> pluralStringResource(R.plurals.wallet_payments, wallet.transactionCount, wallet.transactionCount)
                    else -> wallet.amountText
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(wallet.assetValueText, style = MaterialTheme.typography.headlineSmall)
            val pnl = wallet.pnlEur
            if (pnl != null || wallet.costUnknown) {
                val unknown = stringResource(R.string.value_unknown)
                val approx = if (wallet.costEstimated) APPROX_PREFIX else ""
                Row(modifier = Modifier.fillMaxWidth()) {
                    ValueBlock(
                        stringResource(R.string.invested_label),
                        if (wallet.costUnknown) unknown else approx + StringHelper.formatAmountToString(wallet.costEur),
                        Modifier.weight(1f),
                    )
                    ValueBlock(
                        stringResource(R.string.profit_loss),
                        if (pnl == null) {
                            unknown
                        } else {
                            approx + StringHelper.formatAmountToString(pnl, 2, "€", true) +
                                (wallet.percentText?.let { "\n$it" } ?: "")
                        },
                        Modifier.weight(1f),
                        valueColor = when {
                            pnl == null -> null
                            pnl > 0.0 -> Color(ContextCompat.getColor(context, R.color.trend_positive))
                            pnl < 0.0 -> Color(ContextCompat.getColor(context, R.color.trend_negative))
                            else -> null
                        },
                    )
                    displayAssetValue(context, assets.rewards)?.takeIf { wallet.part == WalletPart.CRYPTO }?.let {
                        ValueBlock(stringResource(R.string.rewards_earned), it, Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

/** The wallet's TWR and IRR in one compact line (the net-worth screen explains them). */
@Composable
private fun ReturnsLine(metrics: ReturnsMetrics, firstDay: LocalDate) {
    fun percent(v: Double?): String =
        v?.let(StringHelper::formatTrendPercent) ?: "–"
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(
            text = stringResource(R.string.wallet_returns_line, percent(metrics.twrAbsolute), percent(metrics.mwrAbsolute)),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = pluralStringResource(
                R.plurals.networth_returns_since, metrics.spanDays, DateFormats.day(firstDay), metrics.spanDays,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ValueBlock(label: String, value: String?, modifier: Modifier = Modifier, valueColor: Color? = null) {
    Column(
        modifier = modifier.padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (value != null) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = valueColor ?: MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun displayAssetValue(context: android.content.Context, raw: String?): String? {
    if (raw == null) return null
    return when (raw) {
        // Same raw-token mapping as the overview screen.
        "no internet connection" -> context.getString(R.string.no_internet_connection)
        "prices loading" -> context.getString(R.string.prices_loading)
        WalletAssets.PRICES_BUSY -> context.getString(R.string.prices_busy)
        else -> raw
    }
}
