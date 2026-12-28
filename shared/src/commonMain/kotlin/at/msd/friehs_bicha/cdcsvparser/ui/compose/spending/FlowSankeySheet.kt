package at.msd.friehs_bicha.cdcsvparser.ui.compose.spending

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.BankBalanceLine
import at.msd.friehs_bicha.cdcsvparser.app.DepotCashLine
import at.msd.friehs_bicha.cdcsvparser.app.DepotFlow
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.FlowSankey
import at.msd.friehs_bicha.cdcsvparser.app.networth.SankeyModel
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.bank_basis_known
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_booked
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_change
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_dialog_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_dialog_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_enter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.depot_cash_later
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_earlier
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_paid_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_paid_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_sales
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_unassigned
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_unassigned_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_unassigned_known
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_depot_unrated
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fees
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_partial_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_desc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_from_savings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_money_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_own
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_selected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_summary
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_summary_savings
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_unnamed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.networth_sankey_hint_pc
import at.msd.friehs_bicha.cdcsvparser.shared.resources.sankey_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tx_kind_tax_withheld
import at.msd.friehs_bicha.cdcsvparser.ui.compose.chart.SankeyChart
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.AppSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberFullSheet
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.rememberSheetSection
import at.msd.friehs_bicha.cdcsvparser.ui.compose.networth.BankBalanceDialog
import at.msd.friehs_bicha.cdcsvparser.ui.compose.tax.TaxNote
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.display.categoryLabelRes
import at.msd.friehs_bicha.cdcsvparser.ui.display.sourceText
import at.msd.friehs_bicha.cdcsvparser.ui.platform.tapText
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.blockingPlural
import at.msd.friehs_bicha.cdcsvparser.util.blockingText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The period a money-flow Sankey shows: a month, a year, or (both null) the whole bank range. */
internal data class FlowSankeyPeriod(val label: String, val year: Int? = null, val month: YearMonth? = null) {
    fun covers(m: YearMonth): Boolean = when {
        month != null -> m == month
        year != null -> m.year == year
        else -> true
    }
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
    val built by produceState<Built?>(null, data, period) {
        value = withContext(Dispatchers.Default) {
            val labels = FlowSankey.Labels(
                moneyIn = getString(Res.string.flows_sankey_money_in),
                fromSavings = getString(Res.string.flows_sankey_from_savings),
                saved = getString(Res.string.flows_save),
                fees = getString(Res.string.flows_fees),
                cash = getString(Res.string.flows_cash),
                unnamed = getString(Res.string.flows_sankey_unnamed),
                // The builder calls these on this worker thread.
                category = { blockingText(categoryLabelRes(it)) },
                broker = { sourceText(it) { res -> blockingText(res) } },
                other = { blockingPlural(Res.plurals.flows_sankey_other, it, it) },
            )
            Built(FlowSankey.build(data.flows.filter { period.covers(it.month) }, labels))
        }
    }
    // Three columns with their names need more than the usual width.
    AppSheet(onDismiss, rememberFullSheet(), pcWidth = 960.dp) {
        Column(
            // The full height at once: a sheet as tall as its content hangs from the bottom,
            // and a broker's diagram opening under the first would throw that one upwards.
            modifier = Modifier
                .fillMaxHeight()
                .pcVerticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            Text(stringResource(Res.string.flows_sankey_title, period.label), style = MaterialTheme.typography.titleMedium)
            val b = built
            val result = b?.result
            when {
                b == null -> Text(stringResource(Res.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
                result == null -> Text(
                    stringResource(Res.string.flows_sankey_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                else -> {
                    var picked by remember(result) { mutableStateOf<FlowSankey.Broker?>(null) }
                    FlowSankeyBody(result, partial) { ids ->
                        val broker = ids.firstNotNullOfOrNull { result.brokers[it] }
                        // A second tap on the same broker closes it.
                        picked = broker.takeIf { it != picked }
                    }
                    val months = data.flows.map { it.month }.filter { period.covers(it) }
                    picked?.let { DepotFlowCard(it, months.min(), months.max()) }
                        ?: if (result.brokers.isNotEmpty()) TaxNote(stringResource(tapText(Res.string.flows_depot_hint, Res.string.flows_depot_hint_pc))) else Unit
                }
            }
        }
    }
}

@Composable
private fun FlowSankeyBody(result: FlowSankey.Result, partial: Boolean, onPicked: (List<String>) -> Unit) {
    val money = { eur: Double -> StringHelper.formatAmountToString(eur) }
    Text(
        if (result.fromSavingsEur > 0) {
            pluralStringResource(
                Res.plurals.flows_sankey_summary_savings,
                result.months,
                money(result.moneyInEur - result.fromSavingsEur),
                money(result.fromSavingsEur),
                result.months,
            )
        } else {
            pluralStringResource(Res.plurals.flows_sankey_summary, result.months, money(result.moneyInEur), result.months)
        },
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
            Res.string.flows_sankey_desc,
            result.model.nodes.filter { it.column != 1 }.joinToString(", ") { "${it.label} ${money(it.value)}" },
        ),
        hint = stringResource(tapText(Res.string.networth_sankey_hint, Res.string.networth_sankey_hint_pc)),
        modifier = Modifier.fillMaxWidth(),
        height = (rows * 26).coerceIn(220, 520).dp,
        nodeGap = 6.dp,
        onPicked = onPicked,
    ) { label, value, _ ->
        val share = if (result.moneyInEur > 0.0) value / result.moneyInEur * 100.0 else 0.0
        stringResource(Res.string.flows_sankey_selected, label, money(value), StringHelper.formatAmountToString(share, 1, "%"))
    }
    if (result.ownEur != 0.0) TaxNote(stringResource(Res.string.flows_sankey_own, money(result.ownEur)))
    if (partial) TaxNote(stringResource(Res.string.flows_partial_bank))
}

/** What the money paid in at [broker] from [from] to [to] did there. */
@Composable
private fun DepotFlowCard(broker: FlowSankey.Broker, from: YearMonth, to: YearMonth) {
    var edits by remember { mutableIntStateOf(0) }
    val read by produceState<DepotFlowRead?>(null, broker, from, to, edits) {
        // The last broker's diagram stays until this one is read.
        val (tradeLines, cashLines) = coreAnswer {
            CoreService.query(DepotFlow.query(from, to, broker.depot)) to CoreService.query(DepotCashLine.query(to, broker.depot))
        }
        val trades = DepotFlow.parse(tradeLines)
        val cash = DepotCashLine.parse(cashLines)
        value = withContext(Dispatchers.Default) {
            val names = Securities.fundNames(Core.walletsFeed.value.orEmpty())
            val labels = DepotFlow.Labels(
                depot = sourceText(broker.depot) { blockingText(it) },
                paidIn = getString(Res.string.flows_depot_paid_in),
                paidOut = getString(Res.string.flows_depot_paid_out),
                sales = getString(Res.string.flows_depot_sales),
                earlierCash = getString(Res.string.flows_depot_earlier),
                unassigned = getString(Res.string.flows_depot_unassigned),
                balance = getString(Res.string.sankey_cash),
                tax = getString(Res.string.tx_kind_tax_withheld),
                asset = { Securities.label(it, names) },
                other = { blockingPlural(Res.plurals.flows_sankey_other, it, it) },
            )
            DepotFlowRead(broker.depot, labels.depot, DepotFlow.build(broker.paidInEur, trades.list, labels, cash?.thenEur, trades.taxEur), trades.unrated, cash)
        }
    }
    val shown = read ?: return
    var editing by remember(shown.key) { mutableStateOf(false) }
    DepotFlowBody(shown.depot, shown.model, shown.unrated, shown.cash) { editing = true }
    if (editing) DepotCashDialog(shown.key, shown.depot, shown.cash?.entry, shown.cash?.others.orEmpty(), onChanged = { edits++ }, onClose = { editing = false })
}

private class DepotFlowRead(
    /** The depot as the core names it, and as it is shown. */
    val key: String,
    val depot: String,
    val model: SankeyModel?,
    val unrated: Int,
    val cash: DepotCashLine?,
)

/** Enters, changes or takes back the cash the user knows is at [depot]; [others] = what else [entry] stands for (a joined depot). */
@Composable
private fun DepotCashDialog(key: String, depot: String, entry: BankBalanceLine?, others: List<BankBalanceLine>, onChanged: () -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val section = rememberSheetSection(BankBalanceLine.KIND, BankBalanceLine::parse, { it.id }, onChanged)
    BankBalanceDialog(
        initial = entry,
        coreRejected = section.coreRejected,
        onEdited = { section.coreRejected = false },
        onDismiss = onClose,
        title = stringResource(Res.string.depot_cash_dialog_title, depot),
        help = stringResource(Res.string.depot_cash_dialog_help),
        onDelete = entry?.let { { scope.launch { if ((others + it).all { e -> section.delete(e) == true }) onClose() } } },
        onSave = { day, eur ->
            scope.launch {
                val line = entry?.copy(day = day, eur = eur)
                    ?: DepotCashLine.entryFor(key, coreAnswer { CoreService.query("DEPOTNAMES") }, day, eur)
                // The sum is one entry from now on: the others are in it.
                if (section.upsert(line.toLine()) == true && others.all { section.delete(it) == true }) onClose()
            }
        },
    )
}

@Composable
fun DepotFlowBody(depot: String, model: SankeyModel?, unrated: Int, cash: DepotCashLine? = null, onEnterCash: () -> Unit = {}) {
    val money = { eur: Double -> StringHelper.formatAmountToString(eur) }
    Column(modifier = Modifier.padding(top = 16.dp)) {
        Text(stringResource(Res.string.flows_depot_title, depot), style = MaterialTheme.typography.titleSmall)
        if (model == null) {
            TaxNote(stringResource(Res.string.flows_depot_empty))
        } else {
            val rows = maxOf(model.nodes.count { it.column == 0 }, model.nodes.count { it.column == 2 })
            SankeyChart(
                model = model,
                columns = 3,
                description = stringResource(
                    Res.string.flows_sankey_desc,
                    model.nodes.filter { it.column != 1 }.joinToString(", ") { "${it.label} ${money(it.value)}" },
                ),
                hint = stringResource(tapText(Res.string.networth_sankey_hint, Res.string.networth_sankey_hint_pc)),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                height = (rows * 26).coerceIn(140, 420).dp,
                nodeGap = 6.dp,
            ) { label, value, _ -> "$label: ${money(value)}" }
            if (model.nodes.any { it.id == DepotFlow.REST }) {
                TaxNote(stringResource(if (cash?.thenEur == null) Res.string.flows_depot_unassigned_hint else Res.string.flows_depot_unassigned_known))
            }
        }
        if (cash != null) {
            TaxNote(stringResource(Res.string.bank_basis_known, DateFormats.day(cash.entry.day), money(cash.entry.eur)))
            if (cash.thenEur == null) TaxNote(stringResource(Res.string.depot_cash_later))
            if (!cash.counted) TaxNote(stringResource(Res.string.depot_cash_booked))
        }
        TextButton(onClick = onEnterCash, modifier = Modifier.a11yTarget()) {
            Text(stringResource(if (cash == null) Res.string.depot_cash_enter else Res.string.depot_cash_change))
        }
        if (unrated > 0) TaxNote(pluralStringResource(Res.plurals.flows_depot_unrated, unrated, unrated))
    }
}
