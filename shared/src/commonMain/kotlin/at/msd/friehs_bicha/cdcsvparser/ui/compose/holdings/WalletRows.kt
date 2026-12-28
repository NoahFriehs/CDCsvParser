package at.msd.friehs_bicha.cdcsvparser.ui.compose.holdings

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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.prices_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.stocks_no_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.value_unknown
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_baseline_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_entered_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_estimated_price
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_incomplete_history
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_outside_name
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_security_subtitle
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallet_transactions
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_cash_negative_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_cash_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_cost_and_pnl
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_part_securities
import at.msd.friehs_bicha.cdcsvparser.shared.resources.wallets_unpriced
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AssetAvatar
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CutText
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.openRow
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rowValue
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.sectionCardColors
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.tabular
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendDownColor
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.trendUpColor
import at.msd.friehs_bicha.cdcsvparser.ui.display.APPROX_PREFIX
import at.msd.friehs_bicha.cdcsvparser.ui.display.PartSummary
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletPart
import at.msd.friehs_bicha.cdcsvparser.ui.display.WalletRow
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper.formatAmountToString
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** A position's result: "≈" on an estimated cost, "–" while it is unknown; null = it has none. */
@Composable
internal fun pnlText(row: WalletRow): String? = if (row.costUnknown) {
    stringResource(Res.string.value_unknown)
} else {
    row.pnlEur?.let { p ->
        (if (row.costEstimated || row.priceEstimated) APPROX_PREFIX else "") + formatAmountToString(p, 2, "€", true) + (row.percentText?.let { " · $it" } ?: "")
    }
}

@Composable
internal fun WalletRowView(row: WalletRow, onClick: () -> Unit) {
    // The outside wallet (coins moved out of the app) shares the
    // currency name with the app wallet: mark it, or two rows read alike.
    val name = row.title ?: row.name
    val displayName = if (row.isOutside) stringResource(Res.string.wallet_outside_name, name) else name
    val subtitle = when {
        row.part == WalletPart.SECURITIES -> stringResource(Res.string.wallet_security_subtitle, row.name, formatAmountToString(row.amountValue, 6, "").trim())
        row.enteredCash -> stringResource(Res.string.wallet_entered_cash)
        // An account's amount is its value: once is enough.
        row.isCard -> pluralStringResource(Res.plurals.wallet_transactions, row.transactionCount, row.transactionCount)
        // The bookkeeping entries carry no rows of their own.
        else -> if (row.isOutside) row.amountText else row.amountText + " · " +
            pluralStringResource(Res.plurals.wallet_transactions, row.transactionCount, row.transactionCount)
    }
    val pnl = pnlText(row)
    val value = if (row.unpriced) stringResource(Res.string.stocks_no_price) else row.assetValueText
    // One a11y node per row: merge all the sub-labels into a single clean
    // description instead of a stream of fragments.
    val baseline = if (row.baselinePrice) stringResource(Res.string.wallet_baseline_price)
    else if (row.priceEstimated) stringResource(Res.string.wallet_estimated_price) else null
    val rowA11y = listOfNotNull(displayName, subtitle, value, baseline, pnl).joinToString(", ") +
        if (row.incompleteHistory) " (" + stringResource(Res.string.wallet_incomplete_history) + ")" else ""
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .openRow(row.walletId)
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
                symbol = row.avatarSymbol,
                colorKey = row.avatarKey,
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
            ) {
                CutText(
                    text = displayName,
                    style = MaterialTheme.typography.titleMedium,
                )
                CutText(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.rowValue()) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium.tabular(),
                )
                if (row.baselinePrice) BaselinePriceLabel()
                if (row.priceEstimated) EstimatedPriceLabel()
                if (pnl != null) {
                    Text(
                        text = pnl,
                        color = trendColor(row.pnlEur),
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
                text = stringResource(Res.string.wallet_incomplete_history),
                style = MaterialTheme.typography.bodySmall,
                color = trendDownColor(),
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
internal fun trendColor(value: Double?): Color = when {
    value == null || value == 0.0 -> MaterialTheme.colorScheme.onSurfaceVariant
    value > 0.0 -> trendUpColor()
    else -> trendDownColor()
}

internal fun partLabel(part: WalletPart): StringResource = when (part) {
    WalletPart.CRYPTO -> Res.string.wallets_part_crypto
    WalletPart.SECURITIES -> Res.string.wallets_part_securities
    WalletPart.CARD -> Res.string.wallets_part_card
    WalletPart.CASH -> Res.string.wallets_part_cash
}

/** Where [result] stands in [line]; the last place, as the cost before it can read the same. */
internal fun resultRange(line: String, result: String): IntRange? =
    line.lastIndexOf(result).takeIf { it >= 0 && result.isNotEmpty() }?.let { it until it + result.length }

/** The part's totals: value, and cost + profit where they mean something. */
@Composable
internal fun PartSummaryCard(summary: PartSummary) {
    Card(shape = CardCorners, colors = sectionCardColors(), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(partLabel(summary.part)), style = MaterialTheme.typography.labelLarge)
            Text((if (summary.valueEstimated) APPROX_PREFIX else "") + summary.valueText, style = MaterialTheme.typography.headlineSmall.tabular())
            if (summary.unpriced > 0) {
                Text(
                    pluralStringResource(Res.plurals.wallets_unpriced, summary.unpriced, summary.unpriced),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (summary.costUnknown) {
                Text(
                    stringResource(
                        Res.string.wallets_cost_and_pnl,
                        stringResource(Res.string.value_unknown),
                        stringResource(Res.string.value_unknown),
                    ),
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                )
                Text(
                    stringResource(Res.string.prices_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val costEur = summary.costEur
            val pnlEur = summary.pnlEur
            if (costEur != null && pnlEur != null) {
                val cost = (if (summary.costEstimated) APPROX_PREFIX else "") + formatAmountToString(costEur)
                val pnl = (if (summary.costEstimated || summary.valueEstimated) APPROX_PREFIX else "") + formatAmountToString(pnlEur, 2, "€", true) +
                    (summary.pnlPercent?.let { " · " + formatAmountToString(it, 2, "%", true) } ?: "")
                val line = stringResource(Res.string.wallets_cost_and_pnl, cost, pnl)
                // Only the result carries its colour: what was invested is neither good nor bad.
                val result = resultRange(line, pnl)
                val pnlColor = trendColor(pnlEur)
                Text(
                    buildAnnotatedString {
                        append(line)
                        if (result != null) addStyle(SpanStyle(color = pnlColor), result.first, result.last + 1)
                    },
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                )
            }
            if (summary.part == WalletPart.CASH) {
                Text(
                    stringResource(Res.string.wallets_cash_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // A currency below zero is money the export shows spent but never
                // arriving: net worth counts it as 0, so say so here.
                if (summary.negativeLeftOut) {
                    Text(
                        stringResource(Res.string.wallets_cash_negative_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
