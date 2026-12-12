package at.msd.friehs_bicha.cdcsvparser.ui.compose

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.R
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPdf
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.app.TaxPriceLine
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.price.StockPriceStore
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import at.msd.friehs_bicha.cdcsvparser.util.TypedNumber
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        value = coreOrBusy { computeOverview(history.mapValues { it.value.points }) } ?: value
    }
    val overview = taxData?.overview
    // Saveable: Back from a figure's rows returns to the year it was opened on.
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<TaxLines.DeemedFund?>(null) }
    var filing by rememberSaveable { mutableStateOf(false) }
    var editingForeignTax by remember { mutableStateOf<Int?>(null) }
    var editingPrice by remember { mutableStateOf<Triple<String, String, LocalDate>?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exported = stringResource(R.string.e1kv_exported)
    val exportFailed = stringResource(R.string.e1kv_export_failed)
    // The export's content, built in the composition (strings) and written once a target is picked.
    var pendingPdf by remember { mutableStateOf<List<E1kvLines.ReportLine>?>(null) }
    var pendingCsv by remember { mutableStateOf<String?>(null) }
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    fun writeTo(uri: Uri?, write: (java.io.OutputStream) -> Unit) {
        if (uri == null) return
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri)?.use(write) != null }.getOrDefault(false)
            }
            toast(if (ok) exported else exportFailed)
        }
    }
    val pdfTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        pendingPdf?.let { lines -> writeTo(uri) { E1kvPdf.write(lines, it) } }
        pendingPdf = null
    }
    val csvTarget = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        pendingCsv?.let { text -> writeTo(uri) { it.write(text.toByteArray(Charsets.UTF_8)) } }
        pendingCsv = null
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
                    stringResource(R.string.tax_disclaimer_short),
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
                    stringResource(R.string.tax_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp, start = 26.dp),
                )
            }
        }
        val o = overview
        if (o == null) {
            Text(stringResource(R.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        // A tapped figure opens its rows; a figure without rows is not tappable.
        fun open(ref: String, label: String): (() -> Unit)? =
            o.rows[ref]?.takeIf { it.isNotEmpty() }?.let { ids -> { onOpenRows(label, ids) } }

        val years = o.allYears
        if (years.isEmpty()) {
            EmptyState(
                icon = R.drawable.ic_receipt_24,
                title = stringResource(R.string.tax_empty_title),
                text = stringResource(R.string.tax_empty),
            )
        } else {
            val shown = selected?.takeIf { it in years } ?: years.first()
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                listOf(R.string.tax_tab_overview, R.string.tax_tab_e1kv).forEachIndexed { index, label ->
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
                val report = e1kvReport(shown, data, o)
                E1kvSection(
                    year = shown,
                    data = data,
                    foreignTaxEur = taxData?.foreignTax?.get(shown),
                    onOpen = { ref, label -> open(ref, label) },
                    onEditForeignTax = { editingForeignTax = shown },
                    onExportPdf = {
                        pendingPdf = report
                        pdfTarget.launch("E1kv-$shown.pdf")
                    },
                    onExportCsv = {
                        pendingCsv = data?.let { E1kvLines.rowsCsv(it, o.disposals, o.secDisposals) }
                        csvTarget.launch("E1kv-$shown-rows.csv")
                    },
                    onCopied = ::toast,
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
                return@Column
            }
            val missingInYear = o.incomplete[shown]
            if (missingInYear != null) {
                TaxNote(
                    pluralStringResource(R.plurals.tax_incomplete, missingInYear, missingInYear),
                    onClick = open("NOPRICE", stringResource(R.string.tax_check)),
                )
            }
            // Moves between the user's wallets keep their lots; a deposit with no
            // matching withdrawal is valued on arrival - both say so, with their rows.
            o.rows["MOVE:$shown"]?.size?.takeIf { it > 0 }?.let { n ->
                TaxNote(
                    pluralStringResource(R.plurals.tax_moves, n, n),
                    onClick = open("MOVE:$shown", stringResource(R.string.tax_moves_label, shown)),
                )
            }
            o.unpairedIn[shown]?.let { n ->
                TaxNote(
                    pluralStringResource(R.plurals.tax_unpaired_in, n, n),
                    onClick = open("UNPAIREDIN:$shown", stringResource(R.string.tax_unpaired_label, shown)),
                )
            }
            o.otherIncome[shown]?.let { eurValue ->
                TaxCard(stringResource(R.string.tax_other_income_title, shown)) {
                    TaxRow(
                        stringResource(R.string.tax_other_income),
                        eur(eurValue),
                        onClick = open("PAIDIN:$shown", stringResource(R.string.tax_other_income_label, shown)),
                    )
                    Text(
                        stringResource(R.string.tax_other_income_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            o.years.firstOrNull { it.year == shown }?.let { year ->
                val sells = "SELL:$shown"
                val salesLabel = stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_crypto))
                TaxCard(stringResource(R.string.tax_crypto_year, shown)) {
                    TaxRow(stringResource(R.string.tax_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(R.string.tax_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(R.string.tax_net), estimate(year.netEur, missingInYear), warn = year.netEur < 0.0)
                    TaxRow(stringResource(R.string.tax_estimate), estimate(year.estimateEur, missingInYear), muted = missingInYear != null)
                    TaxRow(stringResource(R.string.tax_free), eur(year.taxFreeAltEur), onClick = open(sells, salesLabel))
                    if (year.hasSpec) {
                        TaxRow(stringResource(R.string.tax_spec_row), eur(year.specNetEur), warn = year.specNetEur < 0.0, onClick = open(sells, salesLabel))
                    }
                    TaxRow(stringResource(R.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
                    TaxRow(
                        stringResource(R.string.tax_rewards),
                        year.rewards.toString(),
                        onClick = open(
                            "REWARD:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_rewards)),
                        ),
                    )
                }
                val sales = o.disposals.filter { it.date.year == shown }
                if (sales.isNotEmpty()) {
                    TaxCard(stringResource(R.string.tax_sales)) {
                        sales.forEach { d ->
                            TaxRow(
                                stringResource(
                                    R.string.tax_sale_label,
                                    d.date.toString(),
                                    StringHelper.formatAmountToString(d.qty, 8, d.coin),
                                    stringResource(
                                        when {
                                            d.alt -> R.string.tax_alt
                                            d.spec -> R.string.tax_spec
                                            else -> R.string.tax_neu
                                        },
                                    ),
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
                val salesLabel = stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_securities))
                TaxCard(stringResource(R.string.tax_securities_year, shown)) {
                    TaxRow(stringResource(R.string.tax_sec_gains), eur(year.gainsEur), onClick = open(sells, salesLabel))
                    TaxRow(stringResource(R.string.tax_sec_losses), eur(0.0 - year.lossesEur), onClick = open(sells, salesLabel))
                    TaxRow(
                        stringResource(R.string.tax_dividends),
                        eur(year.dividendsEur),
                        onClick = open(
                            "DIV:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_dividends)),
                        ),
                    )
                    TaxRow(
                        stringResource(R.string.tax_interest),
                        eur(year.interestEur),
                        onClick = open(
                            "INT:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_interest)),
                        ),
                    )
                    if (year.deemedEur != 0.0) TaxRow(stringResource(R.string.tax_deemed_row), eur(year.deemedEur))
                    TaxRow(stringResource(R.string.tax_net), estimate(year.netEur, missingInYear), warn = year.netEur < 0.0)
                    TaxRow(stringResource(R.string.tax_sec_estimate), estimate(year.kestEur, missingInYear), muted = missingInYear != null)
                    TaxRow(
                        stringResource(R.string.tax_withheld),
                        eur(year.withheldEur),
                        onClick = open(
                            "TAXPAID:$shown",
                            stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_withheld)),
                        ),
                    )
                    TaxRow(stringResource(R.string.tax_disposals), year.disposals.toString(), onClick = open(sells, salesLabel))
                    TaxNote(stringResource(if (year.withheld) R.string.tax_status_withheld else R.string.tax_status_owed))
                }
                val sales = o.secDisposals.filter { it.date.year == shown }
                if (sales.isNotEmpty()) {
                    TaxCard(stringResource(R.string.tax_sec_sales)) {
                        sales.forEach { d ->
                            TaxRow(
                                stringResource(
                                    R.string.tax_sec_sale_label,
                                    d.date.toString(),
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
            val funds = o.deemedFunds.filter { it.year == shown }
            if (funds.isNotEmpty()) {
                TaxCard(stringResource(R.string.tax_deemed_title, shown)) {
                    val withheldYear = funds.any { it.covered || it.estimate != null }
                    TaxNote(stringResource(if (withheldYear) R.string.tax_deemed_hint_withheld else R.string.tax_deemed_hint))
                    funds.forEach { f ->
                        val estimate = f.estimate
                        TaxRow(
                            fundNames[f.isin]?.let { "${Securities.shortName(it, 28)} (${f.isin})" } ?: f.isin,
                            when {
                                f.covered -> stringResource(R.string.tax_deemed_covered_value)
                                estimate?.eur != null -> "~ " + eur(estimate.eur)
                                else -> f.eur?.let(::eur) ?: stringResource(R.string.tax_deemed_enter)
                            },
                            warn = f.eur == null && estimate?.eur == null && !f.covered,
                            muted = f.covered || estimate?.eur != null,
                            onClick = { editing = f },
                        )
                        when {
                            f.covered -> TaxNote(stringResource(R.string.tax_deemed_covered))
                            estimate?.method == TaxLines.EstimateMethod.SHARE && estimate.perShare != null ->
                                TaxNote(
                                    stringResource(
                                        R.string.tax_deemed_estimate_share,
                                        StringHelper.formatAmountToString(estimate.perShare, 3, "EUR", false),
                                        estimate.sourceDay?.let(::dayText) ?: "-",
                                    ),
                                )
                            estimate?.method == TaxLines.EstimateMethod.FLAT ->
                                TaxNote(stringResource(R.string.tax_deemed_estimate_flat))
                            estimate?.method == TaxLines.EstimateMethod.NONE ->
                                TaxNote(stringResource(R.string.tax_deemed_estimate_none))
                        }
                    }
                }
            }
        }
        val entered = taxData?.taxPrices.orEmpty()
        if (o.uncovered.isNotEmpty() || o.missingPrices.isNotEmpty() || o.skipped.isNotEmpty() ||
            o.deemedYears.isNotEmpty() || o.netSales.isNotEmpty() || entered.isNotEmpty() || o.giftBasis.isNotEmpty()
        ) {
            TaxCard(stringResource(R.string.tax_check)) {
                val checkLabel = stringResource(R.string.tax_check)
                o.giftBasis.forEach { gift ->
                    val day = runCatching { LocalDate.parse(gift.substringAfter(' ')) }.getOrNull()
                    TaxNote(stringResource(R.string.tax_gift_basis, gift.substringBefore(' '), day?.let(::dayText) ?: gift.substringAfter(' ')))
                }
                o.deemedYears.forEach { year ->
                    TaxNote(stringResource(R.string.tax_deemed, year))
                }
                o.netSales.forEach { (year, count) ->
                    TaxNote(pluralStringResource(R.plurals.tax_netsale, count, year, count))
                }
                o.uncovered.forEach { (coin, qty) ->
                    TaxNote(
                        stringResource(R.string.tax_uncovered, StringHelper.formatAmountToString(qty, 8, coin)),
                        onClick = open("UNCOVERED:$coin", "$checkLabel · $coin"),
                    )
                }
                if (o.missingPrices.isNotEmpty()) {
                    TaxNote(
                        pluralStringResource(R.plurals.tax_missing, o.missingPrices.size, o.missingPrices.size),
                        onClick = open("NOPRICE", checkLabel),
                    )
                    // Each missing price can be entered: the figures then use it instead of 0.
                    val needs = taxData?.needs.orEmpty()
                    o.missingPrices.mapNotNull { TaxPriceLine.needOf(it, needs) }.forEach { need ->
                        TaxNote(
                            stringResource(R.string.tax_price_missing_entry, need.second, dayText(need.third)),
                            onClick = { editingPrice = need },
                        )
                    }
                }
                entered.forEach { (price, use) ->
                    TaxNote(
                        stringResource(
                            when (use) {
                                PriceUse.USED -> R.string.tax_price_entered
                                PriceUse.HISTORY -> R.string.tax_price_entered_unused
                                PriceUse.NOT_NEEDED -> R.string.tax_price_entered_unneeded
                            },
                            price.symbol,
                            dayText(price.day),
                            // Entered in EUR: shown in EUR, not the display currency.
                            StringHelper.formatAmountToString(price.eur, 8, "EUR"),
                        ),
                        onClick = { editingPrice = Triple(price.kind, price.symbol, price.day) },
                    )
                }
                o.skipped.forEach { (kind, count) ->
                    TaxNote(
                        pluralStringResource(R.plurals.tax_skipped, count, count, kind),
                        onClick = open("SKIPPED:$kind", "$checkLabel · $kind"),
                    )
                }
            }
        }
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

/** One fund's deemed distribution for a year: save, or remove an entered one. */
@Composable
private fun DeemedDialog(
    fund: TaxLines.DeemedFund,
    label: String,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var text by remember(fund) { mutableStateOf(fund.eur?.let { TypedNumber.editText(it) }.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun write(block: () -> Boolean) {
        scope.launch {
            val ok = coreOrBusy { block() } ?: return@launch
            if (ok) onChanged() else failed = true
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$label · ${fund.year}") },
        text = {
            Column {
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                        failed = false
                    },
                    label = { Text(stringResource(R.string.tax_deemed_amount)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (fund.covered) {
                    Text(
                        stringResource(R.string.tax_deemed_covered),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (invalid || failed) {
                    Text(
                        stringResource(if (invalid) R.string.tax_deemed_invalid else R.string.tax_deemed_failed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val eur = TaxLines.parseAmount(text)
                    if (eur == null) {
                        invalid = true
                    } else {
                        write { CoreService.sheetUpsert(TaxLines.deemedLine(fund.year, fund.isin, eur)) }
                    }
                },
            ) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (fund.eur != null) {
                    TextButton(onClick = { write { CoreService.sheetDeleteEntry(TaxLines.deemedKey(fund.year, fund.isin)) } }) {
                        Text(stringResource(R.string.tax_deemed_remove))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) }
            }
        },
    )
}

/** The overview, its E1kv placement and the entered foreign withholding tax per year. */
/** An entered price: in use, overruled by the history, or asked for by no row. */
private enum class PriceUse { USED, HISTORY, NOT_NEEDED }

private class TaxData(
    val overview: TaxLines.Overview,
    val e1kv: Map<Int, E1kvLines.Year>,
    val foreignTax: Map<Int, Double>,
    /** The entered prices and whether the figures use them. */
    val taxPrices: List<Pair<TaxPriceLine, PriceUse>> = emptyList(),
    /** The tax pass's needs (`PX;<coin>;<day>` / `FX;<cur>;<day>`). */
    val needs: Set<String> = emptySet(),
)

/** The year's E1kv as printed lines: the Kennzahlen, the notes, the year's sales. */
@Composable
private fun e1kvReport(year: Int, data: E1kvLines.Year?, o: TaxLines.Overview): List<E1kvLines.ReportLine> {
    val lines = mutableListOf<E1kvLines.ReportLine>()
    lines += E1kvLines.ReportLine.Heading(stringResource(R.string.e1kv_pdf_title, year))
    E1kvLines.wrap(stringResource(R.string.e1kv_hint), 95).forEach { lines += E1kvLines.ReportLine.Text(it) }
    lines += E1kvLines.ReportLine.Text(stringResource(R.string.e1kv_pdf_created, LocalDate.now().toString()))
    val (e1Rows, kvRows) = data?.kz.orEmpty().partition { it.code == E1kvLines.E1_SPECULATION }
    kvRows.forEach { kz ->
        lines += E1kvLines.ReportLine.Row("KZ ${kz.code}  " + stringResource(kzLabel(kz.code)), E1kvLines.formAmount(kz.amountEur))
    }
    if (e1Rows.isNotEmpty()) lines += E1kvLines.ReportLine.Heading(stringResource(R.string.e1kv_e1_heading))
    e1Rows.forEach { kz ->
        lines += E1kvLines.ReportLine.Row("KZ ${kz.code}  " + stringResource(kzLabel(kz.code)), E1kvLines.formAmount(kz.amountEur))
    }
    data?.notes.orEmpty().forEach { note ->
        noteText(note)?.let { text -> E1kvLines.wrap(text, 95).forEach { lines += E1kvLines.ReportLine.Text(it) } }
    }
    val crypto = o.disposals.filter { it.date.year == year }
    val securities = o.secDisposals.filter { it.date.year == year }
    if (crypto.isNotEmpty() || securities.isNotEmpty()) {
        lines += E1kvLines.ReportLine.Heading(stringResource(R.string.e1kv_pdf_sales, year))
        crypto.forEach { d ->
            lines += E1kvLines.ReportLine.Row(
                "${d.date}  ${d.coin} ${StringHelper.formatAmountToString(d.qty, 8, "", false, respectPrivacy = false).trim()}" +
                    "  (${E1kvLines.formAmount(d.proceedsEur)} - ${E1kvLines.formAmount(d.basisEur)})",
                E1kvLines.formAmount(d.gainEur),
            )
        }
        securities.forEach { d ->
            lines += E1kvLines.ReportLine.Row(
                "${d.date}  ${d.isin} ${StringHelper.formatAmountToString(d.qty, 4, "", false, respectPrivacy = false).trim()}" +
                    "  (${E1kvLines.formAmount(d.proceedsEur)} - ${E1kvLines.formAmount(d.basisEur)})",
                E1kvLines.formAmount(d.gainEur),
            )
        }
    }
    return lines
}

/** A year's foreign withholding tax (one entry per year): save, or remove an entered one. */
@Composable
private fun ForeignTaxDialog(year: Int, current: Double?, onDismiss: () -> Unit, onChanged: () -> Unit) {
    var text by remember { mutableStateOf(current?.let { E1kvLines.formAmount(it) }.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun write(block: () -> Boolean) {
        scope.launch {
            val ok = coreOrBusy { block() } ?: return@launch
            if (ok) onChanged() else invalid = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.e1kv_wht_title, year)) },
        text = {
            Column {
                Text(stringResource(R.string.e1kv_wht_hint), style = MaterialTheme.typography.bodySmall)
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.tax_deemed_amount)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = invalid,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val eur = TaxLines.parseAmount(text)
                if (eur == null) invalid = true
                else write { CoreService.sheetUpsert(E1kvLines.foreignTaxLine(year, eur)) }
            }) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = { write { CoreService.sheetDeleteEntry(E1kvLines.foreignTaxKey(year)) } }) {
                        Text(stringResource(R.string.tax_deemed_remove))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) }
            }
        },
    )
}

/** A price the history cannot answer, entered by hand: save, or remove an entered one. */
@Composable
private fun TaxPriceDialog(
    kind: String,
    symbol: String,
    day: LocalDate,
    current: Double?,
    onDismiss: () -> Unit,
    onChanged: () -> Unit,
) {
    var text by remember { mutableStateOf(current?.let { TypedNumber.editText(it) }.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun write(block: () -> Boolean) {
        scope.launch {
            val ok = coreOrBusy { block() } ?: return@launch
            if (ok) onChanged() else invalid = true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.tax_price_title, symbol, dayText(day))) },
        text = {
            Column {
                Text(stringResource(R.string.tax_price_hint, symbol), style = MaterialTheme.typography.bodySmall)
                TextField(
                    value = text,
                    onValueChange = {
                        text = it
                        invalid = false
                    },
                    label = { Text(stringResource(R.string.tax_price_field)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = invalid,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val eur = TypedNumber.parse(text)?.takeIf { it.isFinite() && it > 0.0 }
                if (eur == null) invalid = true
                else write { CoreService.sheetUpsert(TaxPriceLine(kind, symbol, day, eur).line()) }
            }) { Text(stringResource(R.string.tax_deemed_save)) }
        },
        dismissButton = {
            Row {
                if (current != null) {
                    TextButton(onClick = { write { CoreService.sheetDeleteEntry(TaxPriceLine.keyOf(kind, symbol, day)) } }) {
                        Text(stringResource(R.string.tax_deemed_remove))
                    }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.tax_deemed_cancel)) }
            }
        },
    )
}

/** A tax day as the user reads dates (the locale's medium style). */
private fun dayText(day: LocalDate): String =
    day.format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))

/** The daily EUR rates of every currency in [needs]' FX lines (fetched when missing; blocking). */
internal fun fxRatesFor(needs: List<String>): Map<String, List<Pair<Long, Double>>> {
    val currencies = needs.filter { it.startsWith("FX;") }.map { it.split(';')[1] }.distinct()
    currencies.forEach { StockPriceStore.refreshFxSync(it) }
    return currencies.associateWith { StockPriceStore.fxRate(it)?.second.orEmpty() }
}

/** Asks the core what it needs, answers from the FX and coin histories, runs the overview. */
private fun computeOverview(coins: Map<String, List<Pair<Long, Double>>>): TaxData {
    val needs = CoreService.query("TAXNEEDS")
    val fx = fxRatesFor(needs)
    // Coins whose history does not reach back far enough join the shared
    // pass; its publish re-runs this screen.
    val today = LocalDate.now().toEpochDay()
    needs.filter { it.startsWith("PX;") }
        .mapNotNull { n -> n.split(';').takeIf { it.size == 3 }?.let { it[1] to runCatching { LocalDate.parse(it[2]).toEpochDay() }.getOrNull() } }
        .filter { it.second != null }
        .groupBy({ it.first }, { it.second!! })
        .forEach { (coin, days) ->
            val oldest = days.min()
            val first = coins[coin]?.firstOrNull()?.first
            if (first == null || first > oldest) PriceHistoryPass.ensureAlso(coin, (today - oldest + 1).toInt())
        }
    val entered = CoreService.sheetLines(TaxPriceLine.KIND).mapNotNull(TaxPriceLine::parse)
    val spec = TaxLines.priceSpec(needs, fx, coins, manual = entered.associate { it.need to it.eur })
    return TaxData(
        overview = TaxLines.parse(CoreService.query("TAX;$spec")),
        e1kv = E1kvLines.parse(CoreService.query("E1KV;$spec")),
        foreignTax = E1kvLines.foreignTax(CoreService.sheetLines("QW")),
        taxPrices = entered.map {
            it to when {
                it.need !in needs -> PriceUse.NOT_NEEDED
                TaxLines.historyPrice(it.need, fx, coins) != null -> PriceUse.HISTORY
                else -> PriceUse.USED
            }
        },
        needs = needs.toSet(),
    )
}

@Composable
internal fun TaxCard(title: String, content: @Composable () -> Unit) {
    Card(shape = CardCorners, modifier = Modifier.fillMaxWidth()) {
        // The rows carry the touch-target height themselves: no extra gap.
        Column(modifier = Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 4.dp))
            content()
        }
    }
}

/**
 * A figure; [onClick] (its rows in Activity) adds a chevron and makes the
 * row tappable. Every row has the touch-target height, tappable or not,
 * so a card keeps one rhythm.
 */
@Composable
internal fun TaxRow(
    label: String,
    value: String,
    warn: Boolean = false,
    muted: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .a11yTarget(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                warn -> MaterialTheme.colorScheme.error
                muted -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onSurface
            },
        )
        if (onClick != null) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
internal fun TaxNote(text: String, onClick: (() -> Unit)? = null) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (onClick != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = if (onClick != null) Modifier.clickable(onClick = onClick).a11yTarget() else Modifier,
    )
}

// Always EUR: the figures are for an Austrian return, not the display currency.
private fun eur(v: Double): String = StringHelper.formatAmountToString(v, 2, "EUR", false)

// A year with missing prices: the estimate is only approximate.
private fun estimate(v: Double, missing: Int?): String = if (missing != null) "~" + eur(v) else eur(v)
