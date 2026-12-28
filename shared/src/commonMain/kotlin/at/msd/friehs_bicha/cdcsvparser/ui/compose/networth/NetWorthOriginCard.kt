package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.networth.NetWorthOrigin
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_assets
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_liabilities
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_net
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_stocks
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_desc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_estimated
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_gain
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_loss
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_own
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_paid_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_preliminary
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_rewards
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_total
import at.msd.friehs_bicha.cdcsvparser.shared.resources.origin_unknown
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_crypto
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SankeyChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxRow
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The name of a part of the origin diagram; null = the node in the middle. */
private fun originLabelRes(part: NetWorthOrigin.Part?): StringResource = when (part) {
    null -> Res.string.origin_total
    NetWorthOrigin.Part.OWN -> Res.string.origin_own
    NetWorthOrigin.Part.REWARDS -> Res.string.origin_rewards
    NetWorthOrigin.Part.INCOME -> Res.string.origin_income
    NetWorthOrigin.Part.GAIN -> Res.string.origin_gain
    NetWorthOrigin.Part.BANK -> Res.string.origin_bank
    NetWorthOrigin.Part.ASSETS -> Res.string.networth_row_assets
    NetWorthOrigin.Part.UNKNOWN -> Res.string.origin_unknown
    NetWorthOrigin.Part.NET -> Res.string.networth_row_net
    NetWorthOrigin.Part.LOSS -> Res.string.origin_loss
    NetWorthOrigin.Part.LIABILITIES -> Res.string.networth_row_liabilities
    NetWorthOrigin.Part.PAID_OUT -> Res.string.origin_paid_out
}

/** "Where it came from": the whole history of the net worth; a tapped part splits into crypto, securities and cash. */
@Composable
fun NetWorthOriginCard(origin: NetWorthOrigin.Origin, preliminary: Boolean = false) {
    fun money(eur: Double) = StringHelper.formatAmountToString(eur)
    val model = origin.model.let { m ->
        m.copy(nodes = m.nodes.map { n -> n.copy(label = stringResource(originLabelRes(NetWorthOrigin.Part.entries.firstOrNull { it.name == n.id }))) })
    }
    // By name: the figures move with every price, the tapped part stays.
    var picked by rememberSaveable { mutableStateOf("") }
    Column {
        Text(stringResource(Res.string.origin_title), style = MaterialTheme.typography.titleMedium)
        val rows = maxOf(model.nodes.count { it.column == 0 }, model.nodes.count { it.column == 2 })
        SankeyChart(
            model = model,
            columns = 3,
            description = stringResource(
                Res.string.origin_desc,
                model.nodes.filter { it.column != 1 }.joinToString(", ") { "${it.label} ${money(it.value)}" },
            ),
            hint = stringResource(tapText(Res.string.networth_sankey_hint, Res.string.networth_sankey_hint_pc)),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            height = (rows * 34).coerceIn(180, 300).dp,
            nodeGap = 8.dp,
            onPicked = { ids -> picked = NetWorthOrigin.splitOf(origin, ids)?.first?.name.orEmpty() },
        ) { label, value, _ -> "$label: ${money(value)}" }
        NetWorthOrigin.splitOf(origin, listOf(picked))?.let { (_, split) ->
            listOf(
                Res.string.sankey_crypto to split.cryptoEur,
                Res.string.networth_row_stocks to split.securitiesEur,
                Res.string.sankey_cash to split.cashEur,
            ).filter { it.second <= -0.005 || it.second >= 0.005 }.forEach { (name, eur) -> TaxRow(stringResource(name), money(eur)) }
        }
        TaxNote(stringResource(Res.string.origin_note))
        // Which days stay estimated is only known once the history is there.
        if (preliminary) {
            TaxNote(stringResource(Res.string.origin_preliminary))
        } else if (origin.estimated) {
            TaxNote(stringResource(Res.string.origin_estimated))
        }
    }
}
