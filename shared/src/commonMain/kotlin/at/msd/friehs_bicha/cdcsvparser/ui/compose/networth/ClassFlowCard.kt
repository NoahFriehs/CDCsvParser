package at.msd.friehs_bicha.cdcsvparser.ui.compose.networth

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.ClassFlow
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyInputs
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyKind
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.class_flow_desc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.class_flow_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.class_flow_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.class_flow_overdrawn
import at.msd.friehs_bicha.cdcsvparser.shared.resources.class_flow_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depots_excess
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_row_stocks
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_other
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SankeyChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.display.DepotRow
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.blockingText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

private class ClassFlowRead(val name: String, val model: SankeyModel?)

/** Where the asset class [kind] lies and what it consists of; read again when the figures ([inputs]) move. */
@Composable
internal fun ClassFlowCard(kind: SankeyKind, inputs: SankeyInputs, places: suspend () -> List<DepotRow>) {
    // The last class's diagram stays until this one is read.
    val read by produceState<ClassFlowRead?>(null, kind, inputs) {
        val rows = places()
        value = withContext(Dispatchers.Default) {
            val labels = ClassFlow.Labels(
                name = getString(
                    when (kind) {
                        SankeyKind.CRYPTO -> Res.string.sankey_crypto
                        SankeyKind.STOCKS -> Res.string.networth_row_stocks
                        else -> Res.string.sankey_cash
                    },
                ),
                missing = getString(Res.string.class_flow_missing),
                overdrawn = getString(Res.string.class_flow_overdrawn),
                place = { row -> if (row.isBank) row.depot else sourceText(row.depot) { blockingText(it) } },
                other = { blockingText(Res.string.sankey_other, it) },
            )
            ClassFlowRead(labels.name, ClassFlow.build(kind, rows, labels))
        }
    }
    read?.let { ClassFlowBody(it.name, it.model) }
}

@Composable
fun ClassFlowBody(name: String, model: SankeyModel?) {
    val money = { eur: Double -> StringHelper.formatAmountToString(eur) }
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(stringResource(Res.string.class_flow_title, name), style = MaterialTheme.typography.titleSmall)
        if (model == null) {
            TaxNote(stringResource(Res.string.class_flow_empty))
            return@Column
        }
        val rows = maxOf(model.nodes.count { it.column == 0 }, model.nodes.count { it.column == 2 })
        SankeyChart(
            model = model,
            columns = 3,
            description = stringResource(
                Res.string.class_flow_desc,
                name,
                model.nodes.filter { it.column != 1 }.joinToString(", ") { "${it.label} ${money(it.value)}" },
            ),
            hint = stringResource(tapText(Res.string.networth_sankey_hint, Res.string.networth_sankey_hint_pc)),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            height = (rows * 26).coerceIn(140, 420).dp,
            nodeGap = 6.dp,
        ) { label, value, _ -> "$label: ${money(value)}" }
        // Below a euro a sentence about it is only noise, as in Holdings.
        model.nodes.firstOrNull { it.id == ClassFlow.MISSING && it.value >= 1.0 }?.let { TaxNote(stringResource(Res.string.depots_excess, money(it.value))) }
    }
}
