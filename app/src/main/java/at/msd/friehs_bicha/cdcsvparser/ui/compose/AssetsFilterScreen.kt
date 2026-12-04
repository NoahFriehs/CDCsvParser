package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Column
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.Arrangement
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.ui.display.TransactionRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.app.networth.ReturnsMetrics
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        ) {
            TextField(
                value = selectedWallet?.let { it.title ?: it.name }.orEmpty(),
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.choose_asset)) },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    .fillMaxWidth(),
            )
            ExposedDropdownMenu(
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
                            points = valuePoints,
                            lineColor = toArgbInt(MaterialTheme.colorScheme.primary),
                            labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant),
                            gridColor = toArgbInt(MaterialTheme.colorScheme.outlineVariant),
                            a11yDescription = stringResource(R.string.wallet_value_chart_a11y),
                        )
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
            if (wallet.pnlEur != null) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    ValueBlock(
                        stringResource(R.string.money_spent_label),
                        StringHelper.formatAmountToString(wallet.costEur),
                        Modifier.weight(1f),
                    )
                    ValueBlock(
                        stringResource(R.string.profit_loss),
                        StringHelper.formatAmountToString(wallet.pnlEur, 2, "€", true) +
                            (wallet.percentText?.let { "\n$it" } ?: ""),
                        Modifier.weight(1f),
                        valueColor = when {
                            wallet.pnlEur > 0.0 -> Color(ContextCompat.getColor(context, R.color.trend_positive))
                            wallet.pnlEur < 0.0 -> Color(ContextCompat.getColor(context, R.color.trend_negative))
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
        v?.let { StringHelper.formatAmountToString(it * 100.0, 2, "%", true) } ?: "–"
    Column(modifier = Modifier.padding(top = 4.dp)) {
        Text(
            text = stringResource(R.string.wallet_returns_line, percent(metrics.twrAbsolute), percent(metrics.mwrAbsolute)),
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            text = pluralStringResource(
                R.plurals.networth_returns_since, metrics.spanDays, firstDay.toString(), metrics.spanDays,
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

/** P/L block is colored by the sign of its first number, like the overview. */
@Suppress("unused")
private fun plValueColor(context: android.content.Context, raw: String?): Color? {
    if (raw == null || raw == "no internet connection") return null
    val number = Regex("-?[\\d.]+").find(raw)?.value
        ?.replace(",", ".")?.toDoubleOrNull() ?: return null
    return when {
        number > 0 -> Color(ContextCompat.getColor(context, R.color.trend_positive))
        number < 0 -> Color(ContextCompat.getColor(context, R.color.trend_negative))
        else -> null
    }
}
