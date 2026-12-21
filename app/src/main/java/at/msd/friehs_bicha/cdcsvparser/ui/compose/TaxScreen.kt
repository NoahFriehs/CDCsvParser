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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.util.StringHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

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
        pendingPdf?.let { lines -> writeTo(uri) { it.write(E1kvPdf.render(lines)) } }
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
                    if (year.incomeEur != 0.0) {
                        TaxRow(
                            stringResource(R.string.tax_lending_income),
                            eur(year.incomeEur),
                            onClick = open(
                                "INCOME:$shown",
                                stringResource(R.string.tax_drill_label, shown, stringResource(R.string.tax_lending_income)),
                            ),
                        )
                    }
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
            // Both sides in one year: losses of one offset the other's gains
            // in the assessment, the cards above estimate each alone.
            val combined = o.combined[shown]
            if (combined != null && o.years.any { it.year == shown } && o.secYears.any { it.year == shown }) {
                TaxCard(stringResource(R.string.tax_combined_title, shown)) {
                    TaxRow(stringResource(R.string.tax_combined_base), estimate(combined.baseEur, missingInYear), warn = combined.baseEur < 0.0)
                    if (combined.interestEur != 0.0) TaxRow(stringResource(R.string.tax_combined_interest), eur(combined.interestEur))
                    TaxRow(stringResource(R.string.tax_combined_estimate), estimate(combined.estimateEur, missingInYear), muted = missingInYear != null)
                    TaxRow(stringResource(R.string.tax_withheld), eur(combined.withheldEur))
                    TaxNote(stringResource(R.string.tax_combined_hint))
                }
            }
            val funds = o.deemedFunds.filter { it.year == shown }
            if (funds.isNotEmpty()) {
                TaxCard(stringResource(R.string.tax_deemed_title, shown)) {
                    val withheldYear = funds.any { it.covered || it.estimate != null }
                    TaxNote(stringResource(if (withheldYear) R.string.tax_deemed_hint_withheld else R.string.tax_deemed_hint))
                    funds.forEach { f ->
                        val estimate = f.estimate
                        val estimateEur = estimate?.eur
                        val perShare = estimate?.perShare
                        TaxRow(
                            fundNames[f.isin]?.let { "${Securities.shortName(it, 28)} (${f.isin})" } ?: f.isin,
                            when {
                                f.covered -> stringResource(R.string.tax_deemed_covered_value)
                                estimateEur != null -> "~ " + eur(estimateEur)
                                else -> f.eur?.let(::eur) ?: stringResource(R.string.tax_deemed_enter)
                            },
                            warn = f.eur == null && estimate?.eur == null && !f.covered,
                            muted = f.covered || estimate?.eur != null,
                            onClick = { editing = f },
                        )
                        when {
                            f.covered -> TaxNote(stringResource(R.string.tax_deemed_covered))
                            estimate?.method == TaxLines.EstimateMethod.SHARE && perShare != null ->
                                TaxNote(
                                    stringResource(
                                        R.string.tax_deemed_estimate_share,
                                        StringHelper.formatAmountToString(perShare, 3, "EUR", false),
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
