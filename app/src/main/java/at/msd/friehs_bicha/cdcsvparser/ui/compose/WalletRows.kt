package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.core.content.ContextCompat
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.PartSummary
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString

@Composable
internal fun WalletRowView(row: WalletRow, onClick: () -> Unit) {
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

internal fun partLabel(part: WalletPart): Int = when (part) {
    WalletPart.CRYPTO -> R.string.wallets_part_crypto
    WalletPart.SECURITIES -> R.string.wallets_part_securities
    WalletPart.CARD -> R.string.wallets_part_card
    WalletPart.CASH -> R.string.wallets_part_cash
}

/** The part's totals: value, and cost + profit where they mean something. */
@Composable
internal fun PartSummaryCard(summary: PartSummary, onOpenSpending: () -> Unit) {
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
            val costEur = summary.costEur
            val pnlEur = summary.pnlEur
            if (costEur != null && pnlEur != null) {
                Text(
                    stringResource(
                        R.string.wallets_cost_and_pnl,
                        (if (summary.costEstimated) APPROX_PREFIX else "") + formatAmountToString(costEur),
                        (if (summary.costEstimated) APPROX_PREFIX else "") + formatAmountToString(pnlEur, 2, "€", true) +
                            (summary.pnlPercent?.let { " · " + formatAmountToString(it, 2, "%", true) } ?: ""),
                    ),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = trendColor(context, pnlEur),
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
