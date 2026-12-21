package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.content.res.Resources
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.FlowSankey
import at.msd.friehs_bicha.cdcsvparser.ui.display.RowSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.SOURCE_TAGS
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth

/** The period a money-flow Sankey shows: a month, a year, or (both null) the whole bank range. */
internal data class FlowSankeyPeriod(val label: String, val year: Int? = null, val month: YearMonth? = null) {
    fun covers(m: YearMonth): Boolean = when {
        month != null -> m == month
        year != null -> m.year == year
        else -> true
    }
}

/** The label of a core source tag ("tr", "mapped:<profile>", ...); else the text itself. */
internal fun sourceText(resources: Resources, tag: String): String {
    val source = SOURCE_TAGS[tag.substringBefore(':')] ?: return tag
    if (source == RowSource.MAPPED && tag.contains(':')) return tag.substringAfter(':')
    return resources.getString(source.labelRes)
}

/** A built Sankey, or null once built when the period holds no money in. */
private class Built(val result: FlowSankey.Result?)

/**
 * The money flow of [period] as a Sankey: where the money came from, the
 * money in, and where it went. Own-account moves are named under it (they
 * are part of the saved rest, not money out).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FlowSankeySheet(data: FlowLines.Data, period: FlowSankeyPeriod, partial: Boolean, onDismiss: () -> Unit) {
    val resources = LocalResources.current
    val built by produceState<Built?>(null, data, period) {
        value = withContext(Dispatchers.Default) {
            val labels = FlowSankey.Labels(
                moneyIn = resources.getString(R.string.flows_sankey_money_in),
                fromSavings = resources.getString(R.string.flows_sankey_from_savings),
                saved = resources.getString(R.string.flows_save),
                fees = resources.getString(R.string.flows_fees),
                cash = resources.getString(R.string.flows_cash),
                unnamed = resources.getString(R.string.flows_sankey_unnamed),
                category = { resources.getString(categoryLabelRes(it)) },
                broker = { sourceText(resources, it) },
                other = { resources.getQuantityString(R.plurals.flows_sankey_other, it, it) },
            )
            Built(FlowSankey.build(data.flows.filter { period.covers(it.month) }, labels))
        }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            Text(stringResource(R.string.flows_sankey_title, period.label), style = MaterialTheme.typography.titleMedium)
            val b = built
            val result = b?.result
            when {
                b == null -> Text(stringResource(R.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
                result == null -> Text(
                    stringResource(R.string.flows_sankey_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                else -> FlowSankeyBody(result, partial)
            }
        }
    }
}

@Composable
private fun FlowSankeyBody(result: FlowSankey.Result, partial: Boolean) {
    val money = { eur: Double -> StringHelper.formatAmountToString(eur) }
    Text(
        pluralStringResource(R.plurals.flows_sankey_summary, result.months, money(result.moneyInEur), result.months),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
    val rows = maxOf(
        result.model.nodes.count { it.column == 0 },
        result.model.nodes.count { it.column == 2 },
    )
    SankeyChart(
        model = result.model,
        columns = 3,
        description = stringResource(
            R.string.flows_sankey_desc,
            result.model.nodes.filter { it.column != 1 }.joinToString(", ") { "${it.label} ${money(it.value)}" },
        ),
        hint = stringResource(R.string.networth_sankey_hint),
        modifier = Modifier.fillMaxWidth(),
        height = (rows * 26).coerceIn(220, 520).dp,
        nodeGap = 6.dp,
    ) { label, value, _ ->
        val share = if (result.moneyInEur > 0.0) value / result.moneyInEur * 100.0 else 0.0
        stringResource(R.string.flows_sankey_selected, label, money(value), StringHelper.formatAmountToString(share, 1, "%"))
    }
    if (result.ownEur != 0.0) TaxNote(stringResource(R.string.flows_sankey_own, money(result.ownEur)))
    if (partial) TaxNote(stringResource(R.string.flows_partial_bank))
}
