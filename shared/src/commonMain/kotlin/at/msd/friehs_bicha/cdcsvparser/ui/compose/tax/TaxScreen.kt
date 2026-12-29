package at.msd.friehs_bicha.cdcsvparser.ui.compose.tax

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import at.msd.friehs_bicha.cdcsvparser.app.E1kvLines
import at.msd.friehs_bicha.cdcsvparser.app.E1kvPdf
import at.msd.friehs_bicha.cdcsvparser.app.TaxLines
import at.msd.friehs_bicha.cdcsvparser.core.Core
import at.msd.friehs_bicha.cdcsvparser.core.CoreService
import at.msd.friehs_bicha.cdcsvparser.core.coreAnswer
import at.msd.friehs_bicha.cdcsvparser.core.coreOrBusy
import at.msd.friehs_bicha.cdcsvparser.core.sheetDeleteEntry
import at.msd.friehs_bicha.cdcsvparser.core.sheetUpsert
import at.msd.friehs_bicha.cdcsvparser.price.PriceHistoryPass
import at.msd.friehs_bicha.cdcsvparser.shared.resources.Res
import at.msd.friehs_bicha.cdcsvparser.shared.resources.assets_save_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_export_failed
import at.msd.friehs_bicha.cdcsvparser.shared.resources.e1kv_exported
import at.msd.friehs_bicha.cdcsvparser.shared.resources.ic_receipt_24
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_empty
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_empty_title
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_loading
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_tab_e1kv
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_tab_overview
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_unpaired_in
import at.msd.friehs_bicha.cdcsvparser.shared.resources.tax_unpaired_label
import at.msd.friehs_bicha.cdcsvparser.shared.resources.upload_file
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.CardColumns
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.EmptyState
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.LocalSnackbarHost
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.a11yTarget
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.pcVerticalScroll
import at.msd.friehs_bicha.cdcsvparser.ui.compose.common.showNow
import at.msd.friehs_bicha.cdcsvparser.ui.display.Securities
import at.msd.friehs_bicha.cdcsvparser.ui.nav.rememberModelPost
import at.msd.friehs_bicha.cdcsvparser.ui.platform.SaveTarget
import at.msd.friehs_bicha.cdcsvparser.ui.platform.rememberFileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.conflate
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
    onImport: () -> Unit = {},
) {
    // Re-run when the shared price pass publishes the coins it was asked for,
    // or an entered deemed distribution changed.
    var revision by remember { mutableIntStateOf(0) }
    val model = rememberModelPost()
    val taxData by produceState<TaxData?>(null, revision, model) {
        // Conflated, not a key: a price publish every few hundred ms would cancel a longer calculation again and again.
        snapshotFlow { PriceHistoryPass.history.value }.conflate().collect { history ->
            value = coreAnswer { computeOverview(history.mapValues { it.value.points }) }
            // The end of the pass goes at once.
            withTimeoutOrNull(REBUILD_INTERVAL_MS) { snapshotFlow { PriceHistoryPass.running.value }.first { !it } }
        }
    }
    val overview = taxData?.overview
    // Saveable: Back from a figure's rows returns to the year it was opened on.
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by remember { mutableStateOf<TaxLines.DeemedFund?>(null) }
    var editingKind by remember { mutableStateOf<TaxLines.SecurityKind?>(null) }
    var filing by rememberSaveable { mutableStateOf(false) }
    var editingForeignTax by remember { mutableStateOf<Int?>(null) }
    var editingPrice by remember { mutableStateOf<Triple<String, String, LocalDate>?>(null) }
    val snackbar = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val exported = stringResource(Res.string.e1kv_exported)
    val exportFailed = stringResource(Res.string.e1kv_export_failed)
    // Only the year is kept: the system's save dialog can outlive this activity (a rotation, a kill behind it).
    val notSaved = stringResource(Res.string.assets_save_failed)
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

    CardColumns(
        modifier = Modifier
            .fillMaxSize()
            .pcVerticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        TaxDisclaimer()
        val o = overview
        if (o == null) {
            Text(stringResource(Res.string.tax_loading), style = MaterialTheme.typography.bodyMedium)
            return@CardColumns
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
                action = stringResource(Res.string.upload_file),
                onAction = onImport,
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
                            val ok = coreOrBusy {
                                if (on) CoreService.sheetUpsert(E1kvLines.OPTION_2022_LINE)
                                else CoreService.sheetDeleteEntry(E1kvLines.OPTION_2022_KEY)
                            } ?: return@launch
                            if (!ok) note(notSaved)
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
                return@CardColumns
            }
            val missingInYear = o.incomplete[shown]
            TaxYearNotes(o, shown, ::open)
            if (!o.hasFigures(shown)) Text(stringResource(Res.string.tax_empty), style = MaterialTheme.typography.bodyMedium)
            OtherIncomeCard(o, shown, ::open)
            CryptoYearCards(
                o = o,
                shown = shown,
                missingInYear = missingInYear,
                neuFirstYears = taxData?.neuFirstYears.orEmpty(),
                onNeuFirst = { on ->
                    scope.launch {
                        val ok = coreOrBusy {
                            if (on) CoreService.sheetUpsert(TaxLines.neuFirstLine(shown))
                            else CoreService.sheetDeleteEntry(TaxLines.neuFirstKey(shown))
                        } ?: return@launch
                        if (!ok) note(notSaved)
                        revision++
                    }
                },
                open = ::open,
            )
            SecuritiesYearCards(o, shown, missingInYear, fundNames, ::open)
            CombinedYearCard(o, shown, missingInYear)
            DeemedFundsCard(o, shown, fundNames) { editing = it }
            if (o.secYears.any { it.year == shown }) SecurityKindsCard(o, fundNames) { editingKind = it }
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
    editingKind?.let { security ->
        SecurityKindDialog(
            security = security,
            label = fundNames[security.isin]?.let { Securities.shortName(it, 28) } ?: security.isin,
            onDismiss = { editingKind = null },
            onChanged = {
                editingKind = null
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

/** While prices load the figures are calculated at most this often. */
private const val REBUILD_INTERVAL_MS = 5_000L

/** How long an export waits for the figures after the app was restored behind the save dialog. */
private const val EXPORT_WAIT_MS = 60_000L
