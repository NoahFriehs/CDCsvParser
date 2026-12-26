package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.FlowLines
import at.msd.friehs_bicha.cdcsvparser.app.LiabilityLine
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.cancel
import at.msd.friehs_bicha.cdcsvparser.shared.resources.empty_how_to_get
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_back_years
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_chart_a11y
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_dest_detail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_destinations
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fee_rows
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fees
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fees_card
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fees_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_foreign
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fresh
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fresh_age
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_fresh_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_how_batch
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_how_cover
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_how_exact
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_how_partner
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_how_settled
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_how_taught
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_how_topup
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_import_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_internal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_invest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_kind_cash
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_kind_fee
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_kind_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_kind_internal
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_kind_invest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_kind_spend
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_link_reject
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_link_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_link_undo
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_links
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_months
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_needs_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_newer_period
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_no_bank_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_older_period
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_open_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_add
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_iban
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_invalid
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_own_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_partial_bank
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_per_period
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_raise_alerts
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_raise_alerts_help
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_recurring
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_rejected
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_salary_note
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sankey_show
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_save
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_show_all
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sources
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_spend
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sub_detail
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_sub_raised
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_subscriptions
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_teach_kind
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_teach_link
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_teach_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_teach_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_unmatched
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_unmatched_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.flows_years
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_payments_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ok
import at.msd.friehs_bicha.cdcsvparser.shared.resources.source_other
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.ExportSource
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberNotificationAccess
import at.msd.friehs_bicha.cdcsvparser.util.Privacy
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.UiPrefs
import at.msd.friehs_bicha.cdcsvparser.util.now
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.daysUntil
import kotlinx.datetime.number
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** How many rows a list card shows before "show all". */
private const val LIST_PREVIEW = 8

/** A source whose newest row is older than this reads as stale. */
private const val STALE_DAYS = 45L

/**
 * Where the money comes from and goes: the core classifies every bank row
 * (income, spending, fees, cash, investing, own accounts) and links bank
 * transfers to the broker and card rows they paid for; this screen shows the
 * months or years as bars, lets the user rule on a row, and lists the
 * direct debits, salaries, fees, the data's age and the user's own accounts.
 * A period's money opens as a Sankey; [sankeyRequest] (the top bar's action)
 * opens the whole bank range's.
 */
@Composable
fun FlowsScreen(onImport: () -> Unit = {}, sankeyRequest: Boolean = false, onSankeyRequestHandled: () -> Unit = {}) {
    val model = rememberModelPost()
    var refresh by remember { mutableIntStateOf(0) }
    val data by produceState<FlowLines.Data?>(null, model, refresh) {
        value = coreAnswer { FlowLines.parse(CoreService.query("FLOWS")) }
    }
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
        FlowsContent(d, LocalDate.now(), onImport, onChanged = { refresh++ }, sankeyRequest, onSankeyRequestHandled)
    }
}

private enum class FlowScale { MONTH, YEAR }

/** The flows of [data] (stateless but for the view choices). */
@Composable
fun FlowsContent(
    data: FlowLines.Data,
    today: LocalDate,
    onImport: () -> Unit,
    onChanged: () -> Unit,
    sankeyRequest: Boolean = false,
    onSankeyRequestHandled: () -> Unit = {},
) {
    // The open Sankey and whether its period is only partly bank data.
    var sankey by remember { mutableStateOf<Pair<FlowSankeyPeriod, Boolean>?>(null) }
    val wholeRange = stringResource(Res.string.flows_sankey_all)
    LaunchedEffect(sankeyRequest) {
        if (!sankeyRequest) return@LaunchedEffect
        sankey = FlowSankeyPeriod(wholeRange) to false
        onSankeyRequestHandled()
    }
    sankey?.let { (period, partial) -> FlowSankeySheet(data, period, partial, onDismiss = { sankey = null }) }
    if (data.isEmpty) {
        var guide by remember { mutableStateOf(false) }
        if (guide) ExportGuideSheet(start = ExportSource.BankCsv, onDismiss = { guide = false })
        EmptyState(
            icon = Res.drawable.ic_payments_24,
            title = stringResource(Res.string.flows_empty_title),
            text = stringResource(Res.string.flows_empty),
            action = stringResource(Res.string.flows_import_bank),
            onAction = onImport,
            link = stringResource(Res.string.empty_how_to_get),
            onLink = { guide = true },
        )
        return
    }
    var scale by remember { mutableStateOf(FlowScale.MONTH) }
    var drillYear by remember { mutableStateOf<Int?>(null) }
    var selected by remember(data, scale, drillYear) { mutableStateOf<Int?>(null) }
    val periods = remember(data, scale, drillYear) { periodsOf(data, scale, drillYear) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (data.noBank) TaxNote(stringResource(Res.string.flows_no_bank_note), onClick = onImport)
        ScaleToggle(scale, drillYear) {
            scale = it
            drillYear = null
        }
        drillYear?.let { year ->
            TaxNote(stringResource(Res.string.flows_back_years, year)) { drillYear = null }
        }
        TaxCard(stringResource(Res.string.flows_per_period)) {
            val (violet, teal, amber) = chartSliceColors()
            FlowBarsChart(
                periods = periods,
                selected = selected,
                spendColor = amber,
                otherColor = MaterialTheme.colorScheme.outline,
                investColor = violet,
                saveColor = teal,
                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                gridColor = MaterialTheme.colorScheme.outlineVariant,
                a11yDescription = pluralStringResource(Res.plurals.flows_chart_a11y, periods.size, periods.size),
                onSelect = { selected = it },
            )
            Legend()
            val shown = selected?.let { periods.getOrNull(it) } ?: periods.lastOrNull()
            shown?.let { p ->
                val at = periods.indexOf(p)
                PeriodSteps(
                    label = p.label,
                    onOlder = { selected = at - 1 }.takeIf { at > 0 },
                    onNewer = { selected = at + 1 }.takeIf { at < periods.lastIndex },
                )
                PeriodFigures(p, onShowFlow = { sankey = FlowSankeyPeriod(p.label, p.year, p.month) to p.partial })
                if (scale == FlowScale.YEAR && drillYear == null) {
                    TaxNote(stringResource(Res.string.flows_open_year, p.label)) { drillYear = p.year }
                }
            }
        }
        SourcesCard(data)
        DestinationsCard(data)
        UnmatchedCard(data, onChanged)
        LinksCard(data, onChanged)
        SubscriptionsCard(data)
        SalaryCard(data.salariesByAge, stringResource(Res.string.flows_salary_note), data.jumps)
        FeesCard(data)
        FreshnessCard(data, today)
        OwnAccountsCard(onChanged)
        if (data.foreign > 0) {
            TaxNote(pluralStringResource(Res.plurals.flows_foreign, data.foreign, data.foreign))
        }
    }
}

/** One bar of the chart: a month or a year, its label and figures. */
internal data class FlowPeriod(
    val label: String,
    val year: Int,
    val incomeEur: Double,
    val spendEur: Double,
    val feesEur: Double,
    val cashEur: Double,
    val investEur: Double,
    val internalEur: Double,
    val saveEur: Double,
    /** Bank data covers it fully (income and save known). */
    val bank: Boolean,
    /** Bank data covers part of it (a year): the figures are partial. */
    val partial: Boolean,
    /** The month of a month bar (null for a year). */
    val month: YearMonth? = null,
)

private fun periodsOf(data: FlowLines.Data, scale: FlowScale, drillYear: Int?): List<FlowPeriod> = when {
    scale == FlowScale.YEAR && drillYear == null -> data.years.map { y ->
        FlowPeriod(
            y.year.toString(), y.year, y.incomeEur, y.spendEur, y.feesEur, y.cashEur, y.investEur, y.internalEur,
            y.saveEur, bank = !y.needsBank, // Against the calendar: data that starts in May covers 8 of 8 months it knows.
            partial = !y.needsBank && y.bankMonths < LocalDate.now().let { if (it.year == y.year) it.month.number else 12 },
        )
    }
    else -> (drillYear?.let { FlowLines.monthsOf(data.months, it) } ?: data.months).map { m ->
        FlowPeriod(
            DateFormats.axisMonth(m.month), m.month.year, m.incomeEur, m.spendEur, m.feesEur, m.cashEur,
            m.investEur, m.internalEur, m.saveEur, bank = m.bank, partial = false, month = m.month,
        )
    }
}

@Composable
private fun ScaleToggle(scale: FlowScale, drillYear: Int?, onPick: (FlowScale) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        FlowScale.entries.forEachIndexed { i, s ->
            SegmentedButton(
                selected = scale == s && (s == FlowScale.MONTH || drillYear == null),
                onClick = { onPick(s) },
                shape = SegmentedButtonDefaults.itemShape(i, FlowScale.entries.size),
            ) {
                Text(stringResource(if (s == FlowScale.MONTH) Res.string.flows_months else Res.string.flows_years))
            }
        }
    }
}

@Composable
private fun Legend() {
    val (violet, teal, amber) = chartSliceColors()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        LegendDot(amber, stringResource(Res.string.flows_spend))
        LegendDot(MaterialTheme.colorScheme.outline, stringResource(Res.string.flows_fees_cash))
        LegendDot(violet, stringResource(Res.string.flows_invest))
        LegendDot(teal, stringResource(Res.string.flows_save))
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(10.dp).background(color, CircleShape))
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 4.dp))
    }
}

private fun money(eur: Double): String = StringHelper.formatAmountToString(eur)

/** The shown period with a step to each neighbour: the bars answer only a touch, a screen reader or keyboard needs buttons. */
@Composable
private fun PeriodSteps(label: String, onOlder: (() -> Unit)?, onNewer: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        IconButton(onClick = { onOlder?.invoke() }, enabled = onOlder != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(Res.string.flows_older_period))
        }
        IconButton(onClick = { onNewer?.invoke() }, enabled = onNewer != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(Res.string.flows_newer_period))
        }
    }
}

/** [onShowFlow] opens the period's Sankey (only with bank data: without it the income is unknown). */
@Composable
private fun PeriodFigures(p: FlowPeriod, onShowFlow: () -> Unit) {
    val unknown = "–"
    TaxRow(
        stringResource(Res.string.flows_income),
        if (p.bank) money(p.incomeEur) else unknown,
        onClick = if (p.bank) onShowFlow else null,
    )
    TaxRow(stringResource(Res.string.flows_spend), money(p.spendEur))
    if (p.feesEur != 0.0) TaxRow(stringResource(Res.string.flows_fees), money(p.feesEur))
    if (p.cashEur != 0.0) TaxRow(stringResource(Res.string.flows_cash), money(p.cashEur))
    TaxRow(stringResource(Res.string.flows_invest), money(p.investEur))
    if (p.internalEur != 0.0) TaxRow(stringResource(Res.string.flows_internal), money(p.internalEur))
    TaxRow(stringResource(Res.string.flows_save), if (p.bank) money(p.saveEur) else unknown, warn = p.bank && p.saveEur < 0)
    when {
        !p.bank -> TaxNote(stringResource(Res.string.flows_needs_bank))
        p.partial -> TaxNote(stringResource(Res.string.flows_partial_bank))
    }
    if (p.bank) TaxNote(stringResource(Res.string.flows_sankey_show), onClick = onShowFlow)
}

/** The label of a core source tag ("tr", "mapped:<profile>", ...); else the text itself. */
@Composable
private fun sourceLabel(tag: String): String = sourceText(tag) { stringResource(it) }

/** Who pays money in, all bank data. */
@Composable
private fun SourcesCard(data: FlowLines.Data) {
    if (data.sources.isEmpty()) return
    TaxCard(stringResource(Res.string.flows_sources)) { PartnerList(data.sources) }
}

/** Where the money goes that is no spending: investments and own accounts. */
@Composable
private fun DestinationsCard(data: FlowLines.Data) {
    val groups = listOf(FlowLines.Kind.INVEST, FlowLines.Kind.INTERNAL)
        .map { kind -> kind to data.destinations.filter { it.kind == kind } }
        .filter { it.second.isNotEmpty() }
    if (groups.isEmpty()) return
    TaxCard(stringResource(Res.string.flows_destinations)) {
        for ((kind, list) in groups) key(kind) {
            Text(stringResource(kindLabel(kind)), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            PartnerList(list)
        }
    }
}

@Composable
private fun PartnerList(list: List<FlowLines.Destination>) {
    var all by remember { mutableStateOf(false) }
    (if (all) list else list.take(LIST_PREVIEW)).forEach { dest ->
        val detail = pluralStringResource(
            Res.plurals.flows_dest_detail, dest.rows, dest.rows,
            DateFormats.day(dest.firstDay), DateFormats.day(dest.lastDay),
        )
        TaxRow("${sourceLabel(dest.name)}\n$detail", money(dest.eur))
    }
    if (!all && list.size > LIST_PREVIEW) TaxNote(stringResource(Res.string.flows_show_all, list.size)) { all = true }
}

private fun kindLabel(kind: FlowLines.Kind): StringResource = when (kind) {
    FlowLines.Kind.INVEST -> Res.string.flows_kind_invest
    FlowLines.Kind.INTERNAL -> Res.string.flows_kind_internal
    FlowLines.Kind.SPEND -> Res.string.flows_kind_spend
    FlowLines.Kind.INCOME -> Res.string.flows_kind_income
    FlowLines.Kind.FEE -> Res.string.flows_kind_fee
    FlowLines.Kind.CASH -> Res.string.flows_kind_cash
    FlowLines.Kind.UNKNOWN -> Res.string.source_other
}

private fun howLabel(how: FlowLines.How): StringResource = when (how) {
    FlowLines.How.EXACT -> Res.string.flows_how_exact
    FlowLines.How.COVER -> Res.string.flows_how_cover
    FlowLines.How.PARTNER -> Res.string.flows_how_partner
    FlowLines.How.SETTLED -> Res.string.flows_how_settled
    FlowLines.How.BATCH -> Res.string.flows_how_batch
    FlowLines.How.TOPUP -> Res.string.flows_how_topup
    FlowLines.How.TAUGHT -> Res.string.flows_how_taught
}

@Composable
private fun UnmatchedCard(data: FlowLines.Data, onChanged: () -> Unit) {
    if (data.unmatched.isEmpty()) return
    var all by remember { mutableStateOf(false) }
    var teaching by remember { mutableStateOf<FlowLines.Unmatched?>(null) }
    TaxCard(stringResource(Res.string.flows_unmatched)) {
        TaxNote(stringResource(Res.string.flows_unmatched_hint))
        (if (all) data.unmatched else data.unmatched.take(LIST_PREVIEW)).forEach { u ->
            val detail = DateFormats.day(u.day) + (if (u.recurring) " · " + stringResource(Res.string.flows_recurring) else "")
            val name = Privacy.maskFigures(listOf(u.partner, u.purpose).filter { it.isNotEmpty() }.distinct().joinToString(" · "))
            TaxRow("$name\n$detail", money(u.eur), onClick = { teaching = u })
        }
        if (!all && data.unmatched.size > LIST_PREVIEW) {
            TaxNote(stringResource(Res.string.flows_show_all, data.unmatched.size)) { all = true }
        }
    }
    teaching?.let { u -> TeachDialog(u, onDone = { teaching = null; onChanged() }, onDismiss = { teaching = null }) }
}

/** The user's ruling on one outflow, whatever the app read into it: a kind, or a link to one broker row nearby. */
@Composable
private fun RulingChoices(bankKey: String, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rejected by remember { mutableStateOf(false) }
    val candidates by produceState<List<FlowLines.Candidate>?>(null, bankKey) {
        // A busy core says nothing about the candidates: asked again until it answers.
        value = coreAnswer {
            FlowLines.parseCandidates(CoreService.query("FLOWCAND;" + LiabilityLine.escapeField(bankKey)))
        }
    }
    fun save(otherKey: String?, kind: FlowLines.Kind) {
        scope.launch {
            val ok = coreOrBusy {
                CoreService.sheetUpsert(FlowLines.markLine(FlowLines.markId(bankKey), bankKey, otherKey, kind))
            }
            if (ok == true) onDone() else rejected = ok == false
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(Res.string.flows_teach_kind), style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                FlowLines.Kind.INVEST, FlowLines.Kind.INTERNAL, FlowLines.Kind.SPEND,
                FlowLines.Kind.FEE, FlowLines.Kind.CASH,
            ).forEach { kind ->
                FilterChip(selected = false, onClick = { save(null, kind) }, label = { Text(stringResource(kindLabel(kind))) })
            }
        }
        Text(stringResource(Res.string.flows_teach_link), style = MaterialTheme.typography.labelLarge)
        val list = candidates
        when {
            list == null -> Text(stringResource(Res.string.tax_loading), style = MaterialTheme.typography.bodySmall)
            list.isEmpty() -> Text(stringResource(Res.string.flows_teach_none), style = MaterialTheme.typography.bodySmall)
            else -> list.forEach { c ->
                TaxRow(
                    sourceLabel(c.source) + " · " + DateFormats.day(c.day) + "\n" + Privacy.maskFigures(c.text),
                    money(c.eur),
                    onClick = { save(c.otherKey, FlowLines.Kind.INVEST) },
                )
            }
        }
        if (rejected) {
            Text(stringResource(Res.string.flows_rejected), color = MaterialTheme.colorScheme.error)
        }
    }
}

/** An outflow the app could not explain, and what the user says it is. */
@Composable
private fun TeachDialog(row: FlowLines.Unmatched, onDone: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.flows_teach_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(Privacy.maskFigures(listOf(row.partner, row.purpose).filter { it.isNotEmpty() }.distinct().joinToString(" · ")))
                Text(DateFormats.day(row.day) + " · " + money(row.eur), style = MaterialTheme.typography.bodySmall)
                RulingChoices(row.bankKey, onDone)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun LinksCard(data: FlowLines.Data, onChanged: () -> Unit) {
    if (data.links.isEmpty()) return
    var all by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<FlowLines.Link?>(null) }
    // Newest first: the recent months are the ones a user checks.
    val links = remember(data) { data.links.sortedByDescending { it.day } }
    TaxCard(stringResource(Res.string.flows_links)) {
        (if (all) links else links.take(LIST_PREVIEW)).forEach { l ->
            val target = l.otherSource?.let { sourceLabel(it) } ?: stringResource(kindLabel(l.kind))
            val detail = DateFormats.day(l.day) + " · " + stringResource(howLabel(l.how))
            TaxRow("${Privacy.maskFigures(l.text)} → $target\n$detail", money(l.eur), onClick = { open = l })
        }
        if (!all && links.size > LIST_PREVIEW) TaxNote(stringResource(Res.string.flows_show_all, links.size)) { all = true }
    }
    open?.let { l -> LinkDialog(l, onDone = { open = null; onChanged() }, onDismiss = { open = null }) }
}

/** A link's two rows; a derived one can be rejected, a ruling taken back. */
@Composable
private fun LinkDialog(link: FlowLines.Link, onDone: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var rejected by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.flows_link_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(Privacy.maskFigures(link.text) + " · " + DateFormats.day(link.day) + " · " + money(link.eur))
                Text(stringResource(kindLabel(link.kind)) + " · " + stringResource(howLabel(link.how)))
                link.otherDay?.let { otherDay ->
                    val source = link.otherSource?.let { sourceLabel(it) } ?: ""
                    Text("→ $source · ${DateFormats.day(otherDay)} · ${money(link.otherEur)}")
                }
                if (rejected) Text(stringResource(Res.string.flows_rejected), color = MaterialTheme.colorScheme.error)
                // A wrong link can be corrected to what the transfer is, not only undone.
                RulingChoices(link.bankKey, onDone)
            }
        },
        confirmButton = {
            val taught = link.taughtId
            TextButton(onClick = {
                scope.launch {
                    val ok = coreOrBusy {
                        if (taught != null) {
                            CoreService.sheetDeleteEntry(FlowLines.MARK_KIND + taught)
                        } else {
                            CoreService.sheetUpsert(FlowLines.markLine(FlowLines.markId(link.bankKey), link.bankKey, null, null))
                        }
                    }
                    if (ok == true) onDone() else rejected = ok == false
                }
            }) {
                Text(stringResource(if (taught != null) Res.string.flows_link_undo else Res.string.flows_link_reject))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

@Composable
private fun SubscriptionsCard(data: FlowLines.Data) {
    if (data.subscriptions.isEmpty()) return
    var all by remember { mutableStateOf(false) }
    var alerts by remember { mutableStateOf(UiPrefs.raiseAlerts) }
    // Asked where the alert is switched on (API 33+); denied = the switch
    // stays on, delivery waits for the permission like the other alerts.
    val notifications = rememberNotificationAccess()
    TaxCard(stringResource(Res.string.flows_subscriptions)) {
        SwitchRow(
            label = stringResource(Res.string.flows_raise_alerts),
            supporting = stringResource(Res.string.flows_raise_alerts_help),
            checked = alerts,
            enabled = true,
            onCheckedChange = { on ->
                alerts = on
                UiPrefs.raiseAlerts = on
                if (on) notifications.ask()
            },
        )
        (if (all) data.subscriptions else data.subscriptions.take(LIST_PREVIEW)).forEach { s ->
            val detail = if (s.raised) {
                stringResource(Res.string.flows_sub_raised, money(s.prevEur), money(s.lastEur))
            } else {
                pluralStringResource(Res.plurals.flows_sub_detail, s.payments, s.payments, DateFormats.day(s.firstDay))
            }
            TaxRow("${s.partner.ifEmpty { s.mandate }}\n$detail", money(s.lastEur), warn = s.raised)
        }
        if (!all && data.subscriptions.size > LIST_PREVIEW) {
            TaxNote(stringResource(Res.string.flows_show_all, data.subscriptions.size)) { all = true }
        }
    }
}

@Composable
private fun FeesCard(data: FlowLines.Data) {
    if (data.fees.isEmpty()) return
    TaxCard(stringResource(Res.string.flows_fees_card)) {
        data.fees.sortedByDescending { it.year }.forEach { f ->
            TaxRow(f.year.toString() + "\n" + pluralStringResource(Res.plurals.flows_fee_rows, f.rows, f.rows), money(f.eur))
        }
    }
}

@Composable
private fun FreshnessCard(data: FlowLines.Data, today: LocalDate) {
    if (data.fresh.isEmpty()) return
    TaxCard(stringResource(Res.string.flows_fresh)) {
        TaxNote(stringResource(Res.string.flows_fresh_hint))
        data.fresh.sortedBy { it.lastDay }.forEach { f ->
            val age = f.lastDay.daysUntil(today).coerceAtLeast(0).toInt()
            TaxRow(
                sourceLabel(f.source) + "\n" + DateFormats.day(f.lastDay),
                pluralStringResource(Res.plurals.flows_fresh_age, age, age),
                warn = age > STALE_DAYS,
            )
        }
    }
}

@Composable
private fun OwnAccountsCard(onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    val section = rememberSheetSection(FlowLines.OWN_KIND, FlowLines::parseOwnAccount, { it.id }, onChanged = onChanged)
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<FlowLines.OwnAccount?>(null) }
    TaxCard(stringResource(Res.string.flows_own)) {
        TaxNote(stringResource(Res.string.flows_own_hint))
        section.rows.forEach { a ->
            key(a.id) {
                EditableEntry(
                    name = a.label.ifEmpty { a.iban },
                    onEdit = { editing = a },
                    onDelete = { section.delete(a) },
                    onUndo = section.lineOf(a)?.let(section::undoOf),
                ) {
                    Text(a.label.ifEmpty { a.iban }, style = MaterialTheme.typography.bodyLarge)
                    if (a.label.isNotEmpty()) Text(a.iban, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        TaxNote(stringResource(Res.string.flows_own_add)) { adding = true }
    }
    val initial = editing
    if (!adding && initial == null) return
    fun close() {
        adding = false
        editing = null
    }
    OwnAccountDialog(
        initial = initial,
        coreRejected = section.coreRejected,
        onDismiss = {
            close()
            section.coreRejected = false
        },
        onSave = { iban, label ->
            val line = FlowLines.ownAccountLine(initial?.id ?: ("oa-" + iban.hashCode().toUInt().toString(16)), iban, label)
            scope.launch { if (section.upsert(line) == true) close() }
        },
    )
}

@Composable
private fun OwnAccountDialog(
    /** The account to change; null = a new one. */
    initial: FlowLines.OwnAccount?,
    coreRejected: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    var iban by remember { mutableStateOf(initial?.iban.orEmpty()) }
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    val valid = FlowLines.normalizeIban(iban)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.flows_own_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = iban,
                    onValueChange = { iban = it },
                    label = { Text(stringResource(Res.string.flows_own_iban)) },
                    isError = iban.isNotBlank() && valid == null,
                    supportingText = if (iban.isNotBlank() && valid == null) {
                        { Text(stringResource(Res.string.flows_own_invalid)) }
                    } else {
                        null
                    },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(Res.string.flows_own_label)) },
                    singleLine = true,
                )
                if (coreRejected) Text(stringResource(Res.string.flows_rejected), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = valid != null, onClick = { valid?.let { onSave(it, label) } }) {
                Text(stringResource(Res.string.ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}
