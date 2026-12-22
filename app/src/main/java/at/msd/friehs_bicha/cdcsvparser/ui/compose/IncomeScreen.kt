package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.IncomeLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.app.fxRatesFor
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.empty_how_to_get
import at.msd.friehs_bicha.cdcsvparser.shared.resources.empty_import_broker
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_salaries
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_salary_detail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_by_position
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_cadence_annual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_cadence_irregular
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_cadence_monthly
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_cadence_quarterly
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_cadence_semiannual
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_chart_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_expected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_last_12m
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_net_after_tax
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_next_12m
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_next_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_none_expected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_note_noprice
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_note_noqty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_per_month
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_projection_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_salary_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_source_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.income_source_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.datetime.YearMonth
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * What the portfolio pays: the core groups every dividend, fund distribution
 * and interest payment and projects the next 12 months; this screen supplies
 * the FX rates the core asks for and renders.
 */
@Composable
fun IncomeScreen(
    /** Opens Activity with the rows behind a figure ([label] names them). */
    onOpenRows: (label: String, ids: List<Int>) -> Unit = { _, _ -> },
    onImport: () -> Unit = {},
) {
    val model = rememberModelPost()
    // One load for both, so the empty state never shows before the salaries are in.
    val loaded by produceState<Pair<IncomeLines.Data, List<FlowLines.Salary>>?>(null, model) {
        value = coreOrBusy { loadIncome() to FlowLines.parse(CoreService.query("FLOWS")).salaries } ?: value
    }
    val data = loaded?.first
    val names = remember(data) { Securities.fundNames(Core.walletsFeed.value.orEmpty()) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val d = data
        if (d == null) {
            Text(stringResource(Res.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        IncomeContent(d, names, YearMonth.now(), onOpenRows, onImport, loaded?.second.orEmpty())
    }
}

/** The income view of [data] (stateless: the screenshot test renders it). */
@Composable
internal fun IncomeContent(
    data: IncomeLines.Data,
    names: Map<String, String>,
    current: YearMonth,
    onOpenRows: (label: String, ids: List<Int>) -> Unit,
    onImport: () -> Unit = {},
    /** The salaries the bank data shows (Flows); a card of their own, not in the totals. */
    salaries: List<FlowLines.Salary> = emptyList(),
) {
    if (data.isEmpty && salaries.isEmpty()) {
        var guide by remember { mutableStateOf(false) }
        if (guide) ExportGuideSheet(start = ExportSource.TrCsv, onDismiss = { guide = false })
        EmptyState(
            icon = R.drawable.ic_payments_24,
            title = stringResource(Res.string.income_empty_title),
            text = stringResource(Res.string.income_empty),
            action = stringResource(Res.string.empty_import_broker),
            onAction = onImport,
            link = stringResource(Res.string.empty_how_to_get),
            onLink = { guide = true },
        )
        return
    }
    val cash = stringResource(Res.string.income_source_cash)
    val other = stringResource(Res.string.income_source_other)
    fun nameOf(source: String): String = when (source) {
        IncomeLines.CASH -> cash
        IncomeLines.OTHER -> other
        else -> Securities.shortName(Securities.label(source, names), 32)
    }
    fun amount(eur: Double) = StringHelper.formatAmountToString(eur)

    if (data.isEmpty) {
        SalaryCard(salaries)
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = CardCorners,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(stringResource(Res.string.income_last_12m), style = MaterialTheme.typography.labelLarge)
                Text(amount(data.gross12mEur), style = MaterialTheme.typography.headlineSmall)
                Text(
                    stringResource(Res.string.income_net_after_tax, amount(data.net12mEur)),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(Res.string.income_next_12m, amount(data.projectedEur)),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    stringResource(Res.string.income_projection_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        val months = remember(data, current) { IncomeLines.chartMonths(data.months, current) }
        TaxCard(stringResource(Res.string.income_per_month)) {
            SpendingHistoryChart(
                months = months,
                limitEur = null,
                barColor = toArgbInt(MaterialTheme.colorScheme.secondary),
                overColor = toArgbInt(MaterialTheme.colorScheme.secondary),
                limitColor = toArgbInt(MaterialTheme.colorScheme.tertiary),
                labelColor = toArgbInt(MaterialTheme.colorScheme.onSurfaceVariant),
                gridColor = toArgbInt(MaterialTheme.colorScheme.outlineVariant),
                a11yDescription = pluralStringResource(Res.plurals.income_chart_a11y, months.size, months.size),
            )
            // The newest months with a payment: gross, tax, net, tap = the rows.
            data.months.takeLast(6).reversed().forEach { m ->
                val label = DateFormats.axisMonth(m.month)
                TaxRow(
                    label = label,
                    value = amount(m.grossEur),
                    onClick = data.rows["M:${m.month}"]?.let { ids -> { onOpenRows(label, ids) } },
                )
            }
        }

        TaxCard(stringResource(Res.string.income_by_position)) {
            data.sources.forEach { s ->
                val name = nameOf(s.source)
                val detail = stringResource(cadenceLabel(s.cadence)) + " · " +
                    if (s.projectedEur > 0.0) {
                        stringResource(Res.string.income_next_short, amount(s.projectedEur))
                    } else {
                        stringResource(Res.string.income_none_expected)
                    }
                TaxRow(
                    label = "$name\n$detail",
                    value = amount(s.gross12mEur),
                    muted = s.projectedEur <= 0.0,
                    onClick = data.rows["S:${s.source}"]?.let { ids -> { onOpenRows(name, ids) } },
                )
            }
        }

        if (data.expected.isNotEmpty()) {
            TaxCard(stringResource(Res.string.income_expected)) {
                data.expected.forEach { e ->
                    TaxRow(label = DateFormats.day(e.day) + "  " + nameOf(e.source), value = amount(e.grossEur))
                }
            }
        }

        if (data.unpriced > 0) TaxNote(pluralStringResource(Res.plurals.income_note_noprice, data.unpriced, data.unpriced))
        data.noQty.forEach { TaxNote(stringResource(Res.string.income_note_noqty, nameOf(it))) }

        SalaryCard(salaries)
    }
}

/** Per employer: the last 12 months up to the latest payment, the typical month. */
@Composable
private fun SalaryCard(salaries: List<FlowLines.Salary>) {
    if (salaries.isEmpty()) return
    TaxCard(stringResource(Res.string.flows_salaries)) {
        salaries.forEach { s ->
            val amount = StringHelper.formatAmountToString(s.typicalEur)
            val detail = pluralStringResource(Res.plurals.flows_salary_detail, s.payments, amount, s.payments)
            TaxRow("${s.partner}\n$detail", StringHelper.formatAmountToString(s.last12mEur))
        }
        TaxNote(stringResource(Res.string.income_salary_note))
    }
}

private fun cadenceLabel(c: IncomeLines.Cadence): StringResource = when (c) {
    IncomeLines.Cadence.MONTHLY -> Res.string.income_cadence_monthly
    IncomeLines.Cadence.QUARTERLY -> Res.string.income_cadence_quarterly
    IncomeLines.Cadence.SEMIANNUAL -> Res.string.income_cadence_semiannual
    IncomeLines.Cadence.ANNUAL -> Res.string.income_cadence_annual
    IncomeLines.Cadence.IRREGULAR -> Res.string.income_cadence_irregular
}

/** Asks the core which FX rates its rows need, answers them, runs the income query. */
private fun loadIncome(): IncomeLines.Data {
    val needs = CoreService.query("TAXNEEDS").filter { it.startsWith("FX;") }
    val spec = TaxLines.priceSpec(
        needs,
        fxRatesFor(needs),
        emptyMap(),
        manual = TaxPriceLine.manual(CoreService.sheetLines(TaxPriceLine.KIND)),
    )
    return IncomeLines.parse(CoreService.query("INCOME;$spec"))
}
