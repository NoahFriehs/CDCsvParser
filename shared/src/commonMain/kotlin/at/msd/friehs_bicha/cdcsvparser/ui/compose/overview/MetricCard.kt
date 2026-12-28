package at.msd.friehs_bicha.cdcsvparser.ui.compose.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.core.ParseData
import at.msd.friehs_bicha.cdcsvparser.core.WalletAssets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_value_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_value_cash_no_rate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_balance_flow
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_balance_known
import at.msd.friehs_bicha.cdcsvparser.shared.resources.no_internet_connection
import at.msd.friehs_bicha.cdcsvparser.shared.resources.prices_busy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.prices_loading
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SpendScope
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardCorners
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardValueStyle
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource

/** The cash beside the asset value: the EUR part, then each foreign currency still without a rate. */
@Composable
internal fun cashSubline(data: ParseData?): String? {
    if (data == null) return null
    val parts = listOfNotNull(data.cash?.let { stringResource(Res.string.assets_value_cash, it) }) +
        data.cashNoRate.map { stringResource(Res.string.assets_value_cash_no_rate, it) }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

/** The bank scope's balance under its money spent: entered by the user, or the statement's net flow. */
@Composable
internal fun bankSubline(data: ParseData?, scope: SpendScope?): String? {
    val balance = data?.bankBalance ?: return null
    if (scope != SpendScope.BANK) return null
    return stringResource(if (data.bankAnchored) Res.string.bank_balance_known else Res.string.bank_balance_flow, balance)
}

@Composable
internal fun displayValue(raw: String?): String? {
    if (raw == null) return null
    return when (raw) {
        // Raw tokens the core posts into the map; localized here.
        "no internet connection" -> stringResource(Res.string.no_internet_connection)
        "prices loading" -> stringResource(Res.string.prices_loading)
        WalletAssets.PRICES_BUSY -> stringResource(Res.string.prices_busy)
        else -> raw
    }
}

@Composable
fun MetricCard(
    modifier: Modifier = Modifier,
    iconRes: DrawableResource,
    tint: Color,
    label: String,
    value: String?,
    valueColor: Color? = null,
    /** Emphasized (hero) layer; the other metric cards keep the card one. */
    valueStyle: TextStyle = CardValueStyle,
    /** A small line under the value (e.g. the cash beside the asset value). */
    subline: String? = null,
    /** Controls that pick what the value covers, under the label. */
    controls: (@Composable () -> Unit)? = null,
) {
    Card(
        modifier = modifier,
        shape = CardCorners,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The icon sits in a faint disc of its own tint: the color
                // codes the metric without a saturated block on the card.
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(tint.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        // The label text sits right next to the icon: a second
                        // description would double-announce it.
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                )
            }
            if (controls != null) Box(modifier = Modifier.padding(top = 8.dp)) { controls() }
            if (value != null) {
                Text(
                    text = value,
                    style = valueStyle,
                    color = valueColor ?: MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (subline != null) {
                Text(
                    text = subline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}
