package at.msd.friehs_bicha.cdcsvparser.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPdf
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_export_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_exported
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_receipt_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_check
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_base
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_estimate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_interest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_combined_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_crypto
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_crypto_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_covered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_covered_value
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_enter
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_estimate_flat
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_estimate_none
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_estimate_share
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_hint_withheld
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_deemed_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disclaimer
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disclaimer_short
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_disposals
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_dividends
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_drill_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_estimate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_free
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_gains
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_gift_basis
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_incomplete
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_interest
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_left_out
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_left_out_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_lending_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_losses
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_missing
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_moves
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_moves_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_net
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_netsale
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income_hint
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_other_income_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_entered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_entered_unneeded
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_entered_unused
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_price_missing_entry
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_rewards
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sale_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sales
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_estimate
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_gains
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_losses
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_sale_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_sec_sales
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_securities
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_securities_year
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_skipped
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_spec_row
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_status_mixed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_status_owed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_status_withheld
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_tab_e1kv
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_tab_overview
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_uncovered
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_unpaired_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_unpaired_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_withheld
import at.msd.friehs_bicha.cdcsvparser.ui.display.DateFormats
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SaveTarget
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFileSaver
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Austrian tax overview per year: the core computes every figure from
 * the parsed rows; this screen only supplies the FX rates and coin prices
 * the core asks for (`TAXNEEDS`) and renders. Informational, not tax advice.
 */
@Composable
fun TaxScreen(
    /** Opens Activity with the rows behind a figure ([label] names them). */
    onOpenRows: (label: String, ids: List<Int>) -> Unit = { _, _ -> },
) {
    // Re-run when the shared price pass publishes the coins it was asked for,
    // or an entered deemed distribution changed.
    val history = PriceHistoryPass.history.value
    var revision by remember { mutableIntStateOf(0) }
    val model = rememberModelPost()
    val taxData by produceState<TaxData?>(null, history, revision, model) {
        value = coreAnswer { computeOverview(history.mapValues { it.value.points }) }
    }
    val overview = taxData?.overview
    // Saveable: Back from a figure's rows returns to the year it was opened on.
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<TaxLines.DeemedFund?>(null) }
    var filing by rememberSaveable { mutableStateOf(false) }
    var editingForeignTax by remember { mutableStateOf<Int?>(null) }
    var editingPrice by remember { mutableStateOf<Triple<String, String, LocalDate>?>(null) }
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val exported = stringResource(Res.string.e1kv_exported)
    val exportFailed = stringResource(Res.string.e1kv_export_failed)
    // Only the year is kept: the system's save dialog can outlive this activity (a rotation, a kill behind it).
    var exportYear by rememberSaveable { mutableStateOf<Int?>(null) }
    fun note(text: String) {
        scope.launch { snackbar?.showNow(text) }
    }
    // Builds the content once the target is picked, off the main thread. The file exists by
    // then, so every way out says whether it holds the export.
    fun writeTo(target: SaveTarget?, content: suspend (year: Int, data: TaxData) -> ByteArray) {
        val year = exportYear
        exportYear = null
        if (target == null) return
        scope.launch {
            // After a restore the figures are still being computed.
            val data = year?.let { y ->
                withTimeoutOrNull(EXPORT_WAIT_MS) { snapshotFlow { taxData }.first { it != null && y in it.e1kv } }
            }
            val ok = data != null && withContext(Dispatchers.IO) { runCatching { target.write(content(year, data)) }.isSuccess }
            note(if (ok) exported else exportFailed)
        }
    }
    val savePdf = rememberFileSaver("application/pdf") { target ->
        writeTo(target) { year, data -> E1kvPdf.render(e1kvReport(year, data.e1kv[year], data.overview)) }
    }
    val saveCsv = rememberFileSaver("text/csv") { target ->
        writeTo(target) { year, data ->
            E1kvLines.rowsCsv(data.e1kv.getValue(year), data.overview.disposals, data.overview.secDisposals).encodeToByteArray()
        }
    }
    // Keyed on the model post too: the wallets can land after the overview.
    val fundNames = remember(overview, model) { Securities.fundNames(Core.walletsFeed.value.orEmpty()) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // One quiet line; the full text opens on a tap.
        var disclaimerOpen by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { disclaimerOpen = !disclaimerOpen }
                .a11yTarget(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    stringResource(Res.string.tax_disclaimer_short),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                Icon(
                    if (disclaimerOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (disclaimerOpen) {
                Text(
                    stringResource(Res.string.tax_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 26.dp),
                )
            }
        }
        val o = overview
        if (o == null) {
            Text(stringResource(Res.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        // A tapped figure opens its rows; a figure without rows is not tappable.
        fun open(ref: String, label: String): (() -> Unit)? =
            o.rows[ref]?.takeIf { it.isNotEmpty() }?.let { ids -> { onOpenRows(label, ids) } }

        val years = o.allYears
        if (years.isEmpty()) {
            EmptyState(
                icon = Res.drawable.ic_receipt_24,
                title = stringResource(Res.string.tax_empty_title),
                text = stringResource(Res.string.tax_empty),
            )
        } else {
            val shown = selected?.takeIf { it in years } ?: years.first()
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf(Res.string.tax_tab_overview, Res.string.tax_tab_e1kv).forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = filing == (index == 1),
                        onClick = { filing = index == 1 },
                        shape = SegmentedButtonDefaults.itemShape(index, 2),
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(label)) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                years.forEach { y ->
                    FilterChip(
                        selected = y == shown,
                        onClick = { selected = y },
                        label = { Text(y.toString()) },
                        modifier = Modifier.a11yTarget(),
                    )
                }
            }
            if (filing) {
                val data = taxData?.e1kv?.get(shown)
                E1kvSection(
                    year = shown,
                    data = data,
                    foreignTaxEur = taxData?.foreignTax?.get(shown),
                    onOpen = { ref, label -> open(ref, label) },
                    onEditForeignTax = { editingForeignTax = shown },
                    onExportPdf = {
                        exportYear = shown
                        savePdf("E1kv-$shown.pdf")
                    },
                    onExportCsv = {
                        exportYear = shown
                        saveCsv("E1kv-$shown-rows.csv")
                    },
                    onCopied = ::note,
                    option2022 = data?.notes?.firstNotNullOfOrNull {
                        when (it.code) {
                            "OPT2022" -> false
                            "OPT2022ON" -> true
                            else -> null
                        }
                    },
                    onOption2022 = { on ->
                        scope.launch {
                            coreOrBusy {
                                if (on) CoreService.sheetUpsert(E1kvLines.OPTION_2022_LINE)
                                else CoreService.sheetDeleteEntry(E1kvLines.OPTION_2022_KEY)
                            } ?: return@launch
                            revision++
                        }
                    },
                )
                // What the form's own notes leave out, next to the amounts that rest on it.
                o.unpairedIn[shown]?.let { n ->
                    TaxNote(
                        pluralStringResource(Res.plurals.tax_unpaired_in, n, n),
                        onClick = open("UNPAIREDIN:$shown", stringResource(Res.string.tax_unpaired_label, shown)),
                    )
                }
                CheckCard(taxData, ::open) { editingPrice = it }
                return@Column
            }
            val missingInYear = o.incomplete[shown]
            if (missingInYear != null) {
                TaxNote(
                    pluralStringResource(Res.plurals.tax_incomplete, missingInYear, missingInYear),
                    onClick = open("NOPRICE:$shown", stringResource(Res.string.tax_check)) ?: open("NOPRICE", stringResource(Res.string.tax_check)),
                )
            }
            o.leftOut[shown]?.let { n ->
                TaxNote(
                    pluralStringResource(Res.plurals.tax_left_out, n, n),
                    onClick = open("LEFTOUT:$shown", stringResource(Res.string.tax_left_out_label, shown)),
                )
            }
            // Moves between the user's wallets keep their lots; a deposit with no
            // matching withdrawal is valued on arrival - both say so, with their rows.
            o.rows["MOVE:$shown"]?.size?.takeIf { it > 0 }?.let { n ->
                TaxNote(
                    pluralStringResource(Res.plurals.tax_moves, n, n),
                    onClick = open("MOVE:$shown", stringResource(Res.string.tax_moves_label, shown)),
                )
            }
            o.unpairedIn[shown]?.let { n ->
                TaxNote(
                    pluralStringResource(Res.plurals.tax_unpaired_in, n, n),
                    onClick = open("UNPAIREDIN:$shown", stringResource(Res.string.tax_unpaired_label, shown)),
                )
            }
            if (!o.hasFigures(shown)) Text(stringResource(Res.string.tax_empty), style = MaterialTheme.typography.bodyMedium)
            o.otherIncome[shown]?.let { eurValue ->
                TaxCard(stringResource(Res.string.tax_other_income_title, shown)) {
                    TaxRow(
                        stringResource(Res.string.tax_other_income),
                        eur(eurValue),
                        onClick = open("PAIDIN:$shown", stringResource(Res.string.tax_other_income_label, shown)),
                    )
                    Text(
                        stringResource(Res.string.tax_other_income_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            o.years.firstOrNull { it.year == shown }?.let { year ->
                val sells = "SELL:$shown"
                val salesLabel = stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_crypto))
                TaxCard(stringResource(Res.string.tax_crypto_year, shown)) {
                    TaxRow(stringResource(Res.string.tax_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(Res.string.tax_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(Res.string.tax_net), estimate(year.netEur, missingInYear), warn = year.netEur < 0.0)
                    TaxRow(stringResource(Res.string.tax_estimate), estimate(year.estimateEur, missingInYear), muted = missingInYear != null)
                    TaxRow(stringResource(Res.string.tax_free), eur(year.taxFreeAltEur), onClick = open(sells, salesLabel))
                    if (year.incomeEur != 0.0) {
                        TaxRow(
                            stringResource(Res.string.tax_lending_income),
                            eur(year.incomeEur),
                            onClick = open(
                                "INCOME:$shown",
                                stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_lending_income)),
                            ),
                        )
                    }
                    if (year.hasSpec) {
                        TaxRow(stringResource(Res.string.tax_spec_row), eur(year.specNetEur), warn = year.specNetEur < 0.0, onClick = open(sells, salesLabel))
                    }
                    TaxRow(stringResource(Res.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
                    TaxRow(
                        stringResource(Res.string.tax_rewards),
                        year.rewards.toString(),
                        onClick = open(
                            "REWARD:$shown",
                            stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_rewards)),
                        ),
                    )
                }
                val sales = o.disposals.filter { it.date.year == shown }
                // Alt and Neu held together: which is sold is the taxpayer's
                // choice (from 1.3.2022); offered where it can change a sale.
                val neuFirst = shown in taxData?.neuFirstYears.orEmpty()
                if (shown >= TaxLines.NEU_FIRST_FROM_YEAR && (neuFirst || sales.any { it.alt })) {
                    NeuFirstChoice(
                        on = neuFirst,
                        onChange = { on ->
                            scope.launch {
                                coreOrBusy {
                                    if (on) CoreService.sheetUpsert(TaxLines.neuFirstLine(shown))
                                    else CoreService.sheetDeleteEntry(TaxLines.neuFirstKey(shown))
                                } ?: return@launch
                                revision++
                            }
                        },
                    )
                }
                if (sales.isNotEmpty()) {
                    TaxCard(stringResource(Res.string.tax_sales)) {
                        Stepped(sales, "SELL:$shown") { d ->
                            TaxRow(
                                stringResource(
                                    Res.string.tax_sale_label,
                                    DateFormats.day(d.date),
                                    StringHelper.formatAmountToString(d.qty, 8, d.coin),
                                    stringResource(saleTaxLabel(E1kvLines.saleTax(d))),
                                ),
                                eur(d.gainEur),
                                warn = d.gainEur < 0.0,
                                onClick = open(sells, salesLabel),
                            )
                        }
                    }
                }
            }
            o.secYears.firstOrNull { it.year == shown }?.let { year ->
                val sells = "SSELL:$shown"
                val salesLabel = stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_securities))
                TaxCard(stringResource(Res.string.tax_securities_year, shown)) {
                    TaxRow(stringResource(Res.string.tax_sec_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(Res.string.tax_sec_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
                    TaxRow(
                        stringResource(Res.string.tax_dividends),
                        eur(year.dividendsEur),
                        onClick = open(
                            "DIV:$shown",
                            stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_dividends)),
                        ),
                    )
                    TaxRow(
                        stringResource(Res.string.tax_interest),
                        eur(year.interestEur),
                        onClick = open(
                            "INT:$shown",
                            stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_interest)),
                        ),
                    )
                    if (year.deemedEur != 0.0) TaxRow(stringResource(Res.string.tax_deemed_row), eur(year.deemedEur))
                    TaxRow(stringResource(Res.string.tax_net), estimate(year.netEur, missingInYear), warn = year.netEur < 0.0)
                    TaxRow(stringResource(Res.string.tax_sec_estimate), estimate(year.kestEur, missingInYear), muted = missingInYear != null)
                    TaxRow(
                        stringResource(Res.string.tax_withheld),
                        eur(year.withheldEur),
                        onClick = open(
                            "TAXPAID:$shown",
                            stringResource(Res.string.tax_drill_label, shown, stringResource(Res.string.tax_withheld)),
                        ),
                    )
                    TaxRow(stringResource(Res.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
                    TaxNote(
                        stringResource(
                            when (year.settlement) {
                                TaxLines.Settlement.WITHHELD -> Res.string.tax_status_withheld
                                TaxLines.Settlement.OWED -> Res.string.tax_status_owed
                                TaxLines.Settlement.MIXED -> Res.string.tax_status_mixed
                            },
                        ),
                    )
                }
                val sales = o.secDisposals.filter { it.date.year == shown }
                if (sales.isNotEmpty()) {
                    TaxCard(stringResource(Res.string.tax_sec_sales)) {
                        Stepped(sales, "SSELL:$shown") { d ->
                            TaxRow(
                                stringResource(
                                    Res.string.tax_sec_sale_label,
                                    DateFormats.day(d.date),
                                    StringHelper.formatAmountToString(d.qty, 4, d.isin),
                                ),
                                eur(d.gainEur),
                                warn = d.gainEur < 0.0,
                                onClick = open(sells, salesLabel),
                            )
                        }
                    }
                }
            }
            // Both sides in one year: losses of one offset the other's gains
            // in the assessment, the cards above estimate each alone.
            val combined = o.combined[shown]
            if (combined != null && o.years.any { it.year == shown } && o.secYears.any { it.year == shown }) {
                TaxCard(stringResource(Res.string.tax_combined_title, shown)) {
                    TaxRow(stringResource(Res.string.tax_combined_base), estimate(combined.baseEur, missingInYear), warn = combined.baseEur < 0.0)
                    if (combined.interestEur != 0.0) TaxRow(stringResource(Res.string.tax_combined_interest), eur(combined.interestEur))
                    TaxRow(stringResource(Res.string.tax_combined_estimate), estimate(combined.estimateEur, missingInYear), muted = missingInYear != null)
                    TaxRow(stringResource(Res.string.tax_withheld), eur(combined.withheldEur))
                    TaxNote(stringResource(Res.string.tax_combined_hint))
                }
            }
            val funds = o.deemedFunds.filter { it.year == shown }
            if (funds.isNotEmpty()) {
                TaxCard(stringResource(Res.string.tax_deemed_title, shown)) {
                    val withheldYear = funds.any { it.covered || it.estimate != null }
                    TaxNote(stringResource(if (withheldYear) Res.string.tax_deemed_hint_withheld else Res.string.tax_deemed_hint))
                    funds.forEach { f ->
                        val estimate = f.estimate
                        val estimateEur = estimate?.eur
                        val perShare = estimate?.perShare
                        TaxRow(
                            fundNames[f.isin]?.let { "${Securities.shortName(it, 28)} (${f.isin})" } ?: f.isin,
                            when {
                                f.covered -> stringResource(Res.string.tax_deemed_covered_value)
                                estimateEur != null -> "~ " + eur(estimateEur)
                                else -> f.eur?.let(::eur) ?: stringResource(Res.string.tax_deemed_enter)
                            },
                            warn = f.eur == null && estimate?.eur == null && !f.covered,
                            muted = f.covered || estimate?.eur != null,
                            onClick = { editing = f },
                        )
                        when {
                            f.covered -> TaxNote(stringResource(Res.string.tax_deemed_covered))
                            estimate?.method == TaxLines.EstimateMethod.SHARE && perShare != null ->
                                TaxNote(
                                    stringResource(
                                        Res.string.tax_deemed_estimate_share,
                                        StringHelper.formatAmountToString(perShare, 3, "EUR", false),
                                        estimate.sourceDay?.let(::dayText) ?: "-",
                                    ),
                                )
                            estimate?.method == TaxLines.EstimateMethod.FLAT ->
                                TaxNote(stringResource(Res.string.tax_deemed_estimate_flat))
                            estimate?.method == TaxLines.EstimateMethod.NONE ->
                                TaxNote(stringResource(Res.string.tax_deemed_estimate_none))
                        }
                    }
                }
            }
        }
        CheckCard(taxData, ::open) { editingPrice = it }
    }
    editingPrice?.let { (kind, symbol, day) ->
        TaxPriceDialog(
            kind = kind,
            symbol = symbol,
            day = day,
            current = taxData?.taxPrices?.firstOrNull { (p, _) -> p.kind == kind && p.symbol == symbol && p.day == day }?.first?.eur,
            onDismiss = { editingPrice = null },
            onChanged = {
                editingPrice = null
                revision++
            },
        )
    }
    editingForeignTax?.let { year ->
        ForeignTaxDialog(
            year = year,
            current = taxData?.foreignTax?.get(year),
            onDismiss = { editingForeignTax = null },
            onChanged = {
                editingForeignTax = null
                revision++
            },
        )
    }
    editing?.let { fund ->
        DeemedDialog(
            fund = fund,
            label = fundNames[fund.isin]?.let { Securities.shortName(it, 28) } ?: fund.isin,
            onDismiss = { editing = null },
            onChanged = {
                editing = null
                revision++
            },
        )
    }
}

/** What the figures leave open, for both tabs: missing and entered prices, gifts without a cost, sales beyond the purchases. */
@Composable
private fun CheckCard(
    data: TaxData?,
    open: (ref: String, label: String) -> (() -> Unit)?,
    onEditPrice: (Triple<String, String, LocalDate>) -> Unit,
) {
    val o = data?.overview ?: return
    val entered = data.taxPrices
    if (o.uncovered.isNotEmpty() || o.missingPrices.isNotEmpty() || o.skipped.isNotEmpty() ||
        o.deemedYears.isNotEmpty() || o.netSales.isNotEmpty() || entered.isNotEmpty() || o.giftBasis.isNotEmpty()
    ) {
        TaxCard(stringResource(Res.string.tax_check)) {
            val checkLabel = stringResource(Res.string.tax_check)
            o.giftBasis.forEach { gift ->
                val day = runCatching { LocalDate.parse(gift.substringAfter(' ')) }.getOrNull()
                TaxNote(stringResource(Res.string.tax_gift_basis, gift.substringBefore(' '), day?.let(::dayText) ?: gift.substringAfter(' ')))
            }
            o.deemedYears.forEach { year ->
                TaxNote(stringResource(Res.string.tax_deemed, year))
            }
            o.netSales.forEach { (year, count) ->
                TaxNote(pluralStringResource(Res.plurals.tax_netsale, count, year, count))
            }
            o.uncovered.forEach { (coin, qty) ->
                TaxNote(
                    stringResource(Res.string.tax_uncovered, StringHelper.formatAmountToString(qty, 8, coin)),
                    onClick = open("UNCOVERED:$coin", "$checkLabel · $coin"),
                )
            }
            if (o.missingPrices.isNotEmpty()) {
                TaxNote(
                    pluralStringResource(Res.plurals.tax_missing, o.missingPrices.size, o.missingPrices.size),
                    onClick = open("NOPRICE", checkLabel),
                )
                // Each missing price can be entered: the figures then use it instead of 0.
                val needs = data.needs
                Stepped(o.missingPrices.mapNotNull { TaxPriceLine.needOf(it, needs) }, "NOPRICE") { need ->
                    TaxNote(
                        stringResource(Res.string.tax_price_missing_entry, need.second, dayText(need.third)),
                        onClick = { onEditPrice(need) },
                    )
                }
            }
            entered.forEach { (price, use) ->
                TaxNote(
                    stringResource(
                        when (use) {
                            PriceUse.USED -> Res.string.tax_price_entered
                            PriceUse.HISTORY -> Res.string.tax_price_entered_unused
                            PriceUse.NOT_NEEDED -> Res.string.tax_price_entered_unneeded
                        },
                        price.symbol,
                        dayText(price.day),
                        // Entered in EUR: shown in EUR, not the display currency.
                        StringHelper.formatAmountToString(price.eur, 8, "EUR"),
                    ),
                    onClick = { onEditPrice(Triple(price.kind, price.symbol, price.day)) },
                )
            }
            o.skipped.forEach { (kind, count) ->
                TaxNote(
                    pluralStringResource(Res.plurals.tax_skipped, count, count, kind),
                    onClick = open("SKIPPED:$kind", "$checkLabel · $kind"),
                )
            }
        }
    }
}

/** How long an export waits for the figures after the app was restored behind the save dialog. */
private const val EXPORT_WAIT_MS = 60_000L
